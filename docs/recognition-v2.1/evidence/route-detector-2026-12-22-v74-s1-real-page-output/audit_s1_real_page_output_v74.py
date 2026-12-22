#!/usr/bin/env python3
"""Read-only v74 audit of the implemented W-A S1 real-page output adapter.

It reads repository bytes and the already-finished JUnit XML reports. It runs no
Gradle, model, product entry or filesystem write. It prints one deterministic
JSON line and fails non-zero if an invariant of this bounded implementation drifts.
"""
from __future__ import annotations

import hashlib
import json
import re
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]

MANIFEST_JSON = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/PageManifestJson.kt"
CORE_TEST = "core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/page/PageManifestJsonEncodingTest.kt"
CLI_MAIN = "tools/recognition-cli/src/main/kotlin/com/guitarscore/tools/recognitioncli/Main.kt"
CLI_TEST = "tools/recognition-cli/src/test/kotlin/com/guitarscore/tools/recognitioncli/ManifestJsonTest.kt"
APP_BUILD = "ios/app/build.gradle.kts"
ADAPTER = "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/S1RealPageProducer.kt"
APP_TEST = "ios/app/src/commonTest/kotlin/com/guitarscore/app/recognition/v21/S1RealPageProducerTest.kt"

# Existing files this implementation deliberately did not edit. Their bytes are the
# compatibility boundary: old S1, old product entry, contracts, finalizer stay as-is.
ANCHORED_UNCHANGED = {
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/preprocess/S1PagePreprocessor.kt":
        "8155422e1dda04ff26dc1a41a9d10e15f2363e5080d40d031417a4cb0f656381",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/preprocess/PageImage.kt":
        "648c0d1f02b6a167508e42a7f10f688dfda5a7677179da70983ee29ce7a7f36b",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/preprocess/GrayPng.kt":
        "ccf01e9677987546f1bc7edc4a619fd7ae3defe95af60eccb8640ff3eb3ce99a",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/RecognitionServices.kt":
        "182f46df819e3de869cd681ce81803797c0930f70661e242924fb7180106ec5a",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/PageModels.kt":
        "3031cce806af55660838a22785beb7fff159821f4dc72b99ec44d99b9a78e4df",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/RecognitionPageFinalizer.kt":
        "35daca6b4981ddf5f110117d2a9f45205b1d4b0a65e1a4c15eec3fea9690ac9d",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/contracts/RecognitionContracts.kt":
        "f42b3be09c1b3971b3788849ffbf896bf002dc8f48dd1bbcebbda523f799fecc",
    "contracts/recognition/schema/page-manifest.schema.json":
        "f52c69fee0ac78bf2753246b118dec6fc6414eb08700b1ec855fdd8a10c71722",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/PageRecognition.kt":
        "42ff178fab3278cdcecfc18fe7aa62630cc5bb9f9262a147eb22a2f355c0ec1d",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt":
        "89ce12cf0ece73aa9415f11bdc551df0b03c407b4fd52ab1a1be53eb2e4675c7",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/llm/LlmRuntime.kt":
        "373f498b667b13f0bf7dc0f3228df245ba330e3c39ab08fb6386698d004f4c3e",
}

# Files intentionally added or edited by v74. Hashes identify this evidence snapshot.
IMPLEMENTATION_AND_TESTS = [
    MANIFEST_JSON, CORE_TEST, CLI_MAIN, CLI_TEST, APP_BUILD, ADAPTER, APP_TEST,
]

OLD_CLI_GOLDENS = {
    "rich": {
        "bytes": 1984,
        "sha256": "5a20576e831a504493247bf281de70d73d449a81f4eed8865fbf9b2878558b4b",
    },
    "empty": {
        "bytes": 461,
        "sha256": "63f45e75e7f80448705b10d03d9a42c1af6b22887708264f73efffa2a5fb4957",
    },
}


def text(rel: str) -> str:
    return (ROOT / rel).read_text(encoding="utf-8")


def digest(rel: str) -> str:
    return hashlib.sha256((ROOT / rel).read_bytes()).hexdigest()


def require(condition: bool, message: str) -> None:
    if not condition:
        raise SystemExit("v74 audit failed: " + message)


def production_sources() -> list[Path]:
    paths: list[Path] = []
    for base in ("core", "ios/app/src", "android", "ohos", "tools"):
        directory = ROOT / base
        if not directory.exists():
            continue
        for path in directory.rglob("*.kt"):
            posix = path.relative_to(ROOT).as_posix()
            if (
                "/src/commonMain/" in posix
                or "/src/jvmMain/" in posix
                or "/src/main/" in posix
                or posix.startswith("android/app/src/main/")
            ):
                paths.append(path)
    return sorted(paths)


def matching(paths: list[Path], pattern: str) -> list[str]:
    rx = re.compile(pattern)
    return [p.relative_to(ROOT).as_posix() for p in paths if rx.search(p.read_text(encoding="utf-8"))]


def data_constructor_fields(source: str, name: str) -> list[str]:
    start = source.index("data class " + name + "(")
    end = source.index("\n)", start)
    return re.findall(r"^\s*val\s+(\w+)\s*:", source[start:end], re.MULTILINE)


def junit_summary(pattern: str) -> dict:
    files = sorted(ROOT.glob(pattern))
    require(bool(files), f"missing JUnit XML for {pattern}; run the corresponding Gradle test first")
    total = {"suites": 0, "tests": 0, "failures": 0, "errors": 0, "skipped": 0}
    suites: list[dict] = []
    for file in files:
        root = ET.parse(file).getroot()
        counts = {k: int(root.attrib.get(k, "0")) for k in ("tests", "failures", "errors", "skipped")}
        total["suites"] += 1
        for key, value in counts.items():
            total[key] += value
        suites.append({"name": root.attrib.get("name", ""), **counts})
    return {"totals": total, "suites": suites}


def selected_suite(summary: dict, name_prefix: str) -> dict:
    matches = [s for s in summary["suites"] if s["name"].startswith(name_prefix)]
    require(len(matches) == 1, f"expected one suite {name_prefix}, got {matches}")
    return matches[0]


def main() -> None:
    for rel, expected in ANCHORED_UNCHANGED.items():
        require(digest(rel) == expected, f"anchored unchanged file drifted: {rel}")

    manifest = text(MANIFEST_JSON)
    core_test = text(CORE_TEST)
    cli = text(CLI_MAIN)
    cli_test = text(CLI_TEST)
    app_build = text(APP_BUILD)
    adapter = text(ADAPTER)
    app_test = text(APP_TEST)
    prod = production_sources()

    # ---- Core has the one canonical manifest encoder; the parser still parses strictly. ----
    require("\nobject PageManifestJson {" in manifest, "PageManifestJson is no longer the public core object")
    require("fun encode(m: PageManifest): String = buildString {" in manifest, "canonical encoder missing in core")
    require("fun parse(text: String): PageManifest {" in manifest, "strict parser missing in core")
    require("m.schemaVersion" in manifest and "m.originalPreserved" in manifest, "encoder fields missing")
    require("roundToLong() / 1_000_000.0" in manifest, "six-decimal numeric format missing")
    require("return r.toString()" in manifest, "existing number string form missing")
    require(chr(92) + "u" in manifest and "ch.code < 0x20" in manifest, "control-character escape missing")

    # ---- CLI has only delegation: no second manifest layout/format remains there. ----
    require("object ManifestJson {" in cli, "CLI compatibility entry missing")
    require(
        "fun encode(m: PageManifest): String = PageManifestJson.encode(m)" in cli,
        "CLI ManifestJson.encode is not a direct delegation",
    )
    require("import com.guitarscore.core.recognition.page.PageManifestJson" in cli, "CLI import missing")
    require('append("  \\"schema_version\\": \\""' not in cli, "CLI still contains the old manifest layout")
    require("private fun box(b: BBox): String" not in cli, "CLI still has a second bbox writer")
    require("ManifestJson.encode(m).encodeToByteArray()" in cli, "CLI prepare no longer writes canonical bytes")

    # ---- W-A app adapter: decoded page -> deterministic gray -> unchanged S1 -> one encoded JSON. ----
    require("internal object S1RealPageProducer {" in adapter, "S1RealPageProducer missing")
    require("private val preprocessor = S1PagePreprocessor()" in adapter, "adapter does not use existing S1")
    require(adapter.count("S1PagePreprocessor(") == 1, "adapter has more than one S1 construction")
    require("fun produce(\n        inspection: PageInspection," in adapter, "real inspection is not the adapter input")
    require("config: PreprocessConfig = PreprocessConfig()" in adapter, "explicit S1 config default changed")
    require("measuredSourceDpi: Double? = null" in adapter, "DPI default is not null")
    require("require(pageIndex in 0 until inspection.pageCount)" in adapter, "page range check missing")
    require("require(pageIndex in 0..999)" in adapter, "pNNN page index guard missing")
    require("measuredSourceDpi.isFinite() && measuredSourceDpi > 0.0" in adapter, "explicit DPI validation missing")
    require("val gray = toGrayPage(decoded.width, decoded.height, decoded.rgb)" in adapter,
            "decoded RGB is not converted to S1 GrayPage")
    require("((77 * r + 150 * g + 29 * b) shr 8)" in adapter, "deterministic RGB-to-gray formula changed")
    require("require(rgb.size.toLong() == expectedRgbBytes)" in adapter, "RGB exact length guard missing")
    require("S1SourceByteBasis.CANONICAL_GRAY_PNG else S1SourceByteBasis.ORIGINAL_PAGE_FILE" in adapter,
            "source-byte basis selection missing")
    require("val originalBytes = if (file.isPdf) null else file.bytes" in adapter,
            "PDF must not pass whole container; images must pass original bytes")
    require("originalBytes = originalBytes" in adapter and "sourceDpi = measuredSourceDpi" in adapter
            and "pageIndex = pageIndex" in adapter, "S1 inputs changed")
    require("val started = TimeSource.Monotonic.markNow()" in adapter and
            "val s1ElapsedMs = started.elapsedNow().inWholeMilliseconds" in adapter,
            "S1-only elapsed measurement missing")
    require("val manifestJson = PageManifestJson.encode(raw.manifest)" in adapter,
            "manifest is not encoded once by core")
    require("val typedManifest = PageManifestJson.parse(manifestJson)" in adapter,
            "canonical readback missing")
    require("require(PageManifestJson.encode(typedManifest) == manifestJson)" in adapter,
            "readback byte-reproducibility guard missing")
    require("outcome = raw.copy(manifest = typedManifest)" in adapter,
            "typed manifest is not normalized to the exact emitted bytes")
    require("manifestSha256 = Sha256.hex(manifestJson.encodeToByteArray())" in adapter,
            "manifest SHA is not over exact manifest bytes")
    require("quality.status" not in adapter, "adapter must return real S1 status without filtering")
    require("recognition/v21" in ADAPTER and "S1CapturedPage" not in adapter and "LineResult" not in adapter,
            "adapter is not the bounded S1-only object")
    require(data_constructor_fields(adapter, "S1RealPageOutput") ==
            ["outcome", "manifestJson", "manifestSha256", "sourceByteBasis", "s1ElapsedMs"],
            "S1RealPageOutput fields changed")
    adapter_imports = sorted(re.findall(r"^import\s+([\w.]+)$", adapter, re.MULTILINE))
    require(adapter_imports == sorted([
        "com.guitarscore.app.omr.PageInspection",
        "com.guitarscore.core.recognition.PreprocessOutcome",
        "com.guitarscore.core.recognition.page.PageManifestJson",
        "com.guitarscore.core.recognition.preprocess.GrayPage",
        "com.guitarscore.core.recognition.preprocess.PreprocessConfig",
        "com.guitarscore.core.recognition.preprocess.S1PagePreprocessor",
        "com.guitarscore.core.recognition.preprocess.Sha256",
        "kotlin.time.TimeSource",
    ]), f"adapter imports are not S1-only: {adapter_imports}")

    # ---- App can see the new module, but no product/UI/recognition entry calls the adapter yet. ----
    require('implementation(project(":core:llmomr"))' in app_build, "old product module dependency removed")
    require('implementation(project(":core:recognition"))' in app_build, "new module dependency missing")
    adapter_callsites = matching(prod, r"\bS1RealPageProducer\b")
    require(adapter_callsites == [ADAPTER], f"S1 adapter unexpectedly wired into product: {adapter_callsites}")
    new_s1_constructor_sites = matching(prod, r"\bS1PagePreprocessor\s*\(")
    require(sorted(new_s1_constructor_sites) == sorted([CLI_MAIN, ADAPTER]),
            f"unexpected new S1 construction site: {new_s1_constructor_sites}")
    capture_defs = matching(prod, r"\bclass\s+S5CapturedPage\b|\bdata class\s+S5CapturedPage\b")
    require(capture_defs == [], f"S5 capture unexpectedly defined: {capture_defs}")

    # ---- Tests explicitly pin old CLI bytes and both sides of the real-page boundary. ----
    for key, golden in OLD_CLI_GOLDENS.items():
        require(golden["sha256"] in core_test, f"pre-change CLI golden SHA missing: {key}")
        require(f"assertEquals({golden['bytes']}," in core_test, f"pre-change CLI golden length missing: {key}")
    require("coreEncoderMatchesPreChangeCliGoldenBytes" in core_test, "golden test missing")
    require("parseReturnsExactlyTheCanonicalizedManifestAndReencodesIdentically" in core_test, "roundtrip test missing")
    require("nonFiniteManifestNumbersAreRejectedByEncoder" in core_test, "non-finite test missing")
    require("assertEquals(PageManifestJson.encode(m), json)" in cli_test, "CLI parity assertion missing")
    for token in (
        "decodedSingleImagePageProducesCanonicalManifestRealCropsAndNoInventedDpi",
        "pdfPageNeverHashesWholeContainerAndUsesCanonicalGrayPngPageHash",
        "rgbToGrayIsExactLegacyFormulaAndRejectsWrongByteCounts",
        "skippedBlankPageStaysSkippedWithCanonicalManifestAndNoCrops",
        "rejectedDarkPageStaysRejectedWithRealReasonAndNoFakeSuccessPage",
        "s1InMemoryDoublePrecisionIsNormalizedToTheExactCanonicalManifestBytes",
        "invalidPageOrDecodedRgbIsRejectedBeforeAnyS1Result",
    ):
        require(token in app_test, f"adapter test missing: {token}")
    require("assertNotEquals(raw.manifest, result.outcome.manifest)" in app_test,
            "precision-normalization test no longer proves the raw/readback difference")
    require("assertEquals(PageManifestJson.parse(result.manifestJson), result.outcome.manifest)" in app_test,
            "exact typed/raw manifest equality assertion missing")

    # ---- Real JUnit results from this round. No test is re-run by this read-only audit. ----
    core_results = junit_summary("core/recognition/build/test-results/jvmTest/*.xml")
    cli_results = junit_summary("tools/recognition-cli/build/test-results/test/*.xml")
    app_results = junit_summary("ios/app/build/test-results/jvmTest/*.xml")
    require(core_results["totals"] == {"suites": 27, "tests": 330, "failures": 0, "errors": 0, "skipped": 0},
            f"core JUnit totals changed: {core_results['totals']}")
    require(cli_results["totals"] == {"suites": 7, "tests": 26, "failures": 0, "errors": 0, "skipped": 0},
            f"CLI JUnit totals changed: {cli_results['totals']}")
    require(app_results["totals"] == {"suites": 104, "tests": 830, "failures": 0, "errors": 0, "skipped": 0},
            f"app JUnit totals changed: {app_results['totals']}")
    encode_suite = selected_suite(core_results, "PageManifestJsonEncodingTest")
    adapter_suite = selected_suite(app_results, "S1RealPageProducerTest")
    cli_suite = selected_suite(cli_results, "com.guitarscore.tools.recognitioncli.ManifestJsonTest")
    require(encode_suite["tests"] == 3 and adapter_suite["tests"] == 7 and cli_suite["tests"] == 1,
            "new/touched test suite counts changed")

    report = {
        "audit": "V21-203 W-A v74 S1 real page output",
        "status": "bounded_s1_adapter_implemented_and_tested_not_wired_into_product",
        "anchored_unchanged": {rel: digest(rel) for rel in sorted(ANCHORED_UNCHANGED)},
        "implementation_and_tests": {rel: digest(rel) for rel in sorted(IMPLEMENTATION_AND_TESTS)},
        "single_manifest_encoder": {
            "core": "PageManifestJson.encode",
            "cli": "tools.recognitioncli.ManifestJson.encode delegates to core PageManifestJson.encode",
            "pre_change_cli_goldens": OLD_CLI_GOLDENS,
            "golden_note": "fixtures captured from the installed pre-change CLI before editing; exact bytes are pinned in core test",
        },
        "adapter": {
            "entry": "S1RealPageProducer.produce(PageInspection, PreprocessConfig, measuredSourceDpi?)",
            "output_fields": data_constructor_fields(adapter, "S1RealPageOutput"),
            "image_source_basis": "ORIGINAL_PAGE_FILE / SHA-256 of selected image bytes",
            "pdf_source_basis": "CANONICAL_GRAY_PNG / SHA-256 of S1 canonical gray PNG; whole PDF bytes never passed",
            "dpi": "default measuredSourceDpi=null -> manifest source.dpi=null; config target 600.0 is render_dpi only in that case",
            "statuses": "S1 pass/skipped/reject returned unchanged; no S1 status filtering in adapter",
            "normalization": "encode once -> strict parse -> require re-encode identical -> raw.copy(manifest=typed); crops/cropPngs untouched",
            "s1_only_elapsed": True,
            "not": ["S5CapturedPage", "AcceptedPage", "LineResult", "RecognitionPageEvidenceBundle", "Score", "MusicXML"],
        },
        "product_wiring": {
            "legacy_path_bytes_unchanged": True,
            "app_dependencies": ["core:llmomr (existing)", "core:recognition (new, used only by W-A boundary)"],
            "s1_real_page_producer_production_callsites": adapter_callsites,
            "s1_production_constructor_sites": sorted(new_s1_constructor_sites),
            "product_path_switched": False,
        },
        "tests": {
            "core_recognition_jvm": core_results["totals"],
            "tools_recognition_cli": cli_results["totals"],
            "ios_app_jvm": app_results["totals"],
            "new_manifest_encoder_tests": encode_suite["tests"],
            "new_real_page_adapter_tests": adapter_suite["tests"],
            "touched_cli_manifest_tests": cli_suite["tests"],
            "note": "counts read from JUnit XML produced by this round's --rerun-tasks Gradle runs; audit itself does not run Gradle",
        },
        "boundary": {
            "frozen_contracts_unchanged": True,
            "existing_components_unchanged": True,
            "new_freeze_or_wire_version": False,
            "real_model_or_recognition_run": False,
            "real_product_acceptance_k1_k6": False,
            "not_claimed": "real recognition accuracy, performance, full S1-S4 capture, page bundle, Score, K1-K6",
        },
    }
    print(json.dumps(report, ensure_ascii=False, sort_keys=True, separators=(",", ":")))


if __name__ == "__main__":
    main()
