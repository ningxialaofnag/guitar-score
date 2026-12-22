package com.guitarscore.core.recognition.page

import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.ManifestSystem
import com.guitarscore.core.recognition.contracts.PageManifest
import com.guitarscore.core.recognition.contracts.PageQuality
import com.guitarscore.core.recognition.contracts.PageQualityCheck
import com.guitarscore.core.recognition.contracts.RecognitionSchemaVersions
import com.guitarscore.core.recognition.contracts.SourceInfo
import com.guitarscore.core.recognition.contracts.StageVersion
import com.guitarscore.core.recognition.contracts.Transform
import com.guitarscore.core.recognition.preprocess.Sha256
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PageManifestJsonEncodingTest {
    private val hashA = "a".repeat(64)
    private val hashB = "b".repeat(64)

    private val rich = PageManifest(
        pageIndex = 2,
        pageId = "p002",
        preprocessVersion = "v21-s1-0.2-r\"c\\x\n\t\u0001é",
        renderDpi = 600.0,
        source = SourceInfo(hashA, 1200, 1600, null),
        systems = listOf(
            ManifestSystem(
                "p002-s01", 1,
                BBox(64.0, 872.0, 4949.0, 7015.5), "derived/v21-s1-0.2/p002/p002-s01.png",
                hashA, listOf(4885, 577),
                Transform(64.0, 872.0, 1.0, 1.0, 0.0, null), 30.25,
            ),
            ManifestSystem(
                "p002-s02", 2,
                BBox(12.3456789, 0.0, 1200.0, 1600.0000004), "derived/\"quoted\"/p002/s02\\x.png",
                hashB, listOf(1200, 1600),
                Transform(
                    -1.5, 2.25, 0.9999999, 1.0000001, -0.4,
                    listOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0),
                ),
                16.0,
            ),
        ),
        noStaff = false,
        quality = PageQuality(
            "pass",
            listOf(
                PageQualityCheck("resolution", "pass", "1200x1600", ">=600x800", null),
                PageQualityCheck("contrast\t\"q\"", "warn", "range=3", "range>=28", "line1\nline2\r\\ \u0001 control"),
            ),
        ),
        warnings = listOf(
            "已去斜 0.4°（小角度重采样，仅作用于派生裁图，原图像素未改）。",
            "quote \" slash \\ tab\t line\n next \u0001 control 中文",
        ),
        stageVersions = listOf(
            StageVersion("s1-page-geometry", "v21-s1-0.2", hashA),
            StageVersion("s1-png-\"encoder\"\n", "stored-deflate-png-1.0", null),
        ),
        schemaVersion = RecognitionSchemaVersions.PAGE_MANIFEST,
        originalPreserved = true,
    )

    private val empty = PageManifest(
        pageIndex = 0,
        pageId = "p000",
        preprocessVersion = "v21-s1-0.2",
        renderDpi = 600.0,
        source = SourceInfo(hashB, 800, 1200, 300.5),
        systems = emptyList(),
        noStaff = true,
        quality = PageQuality("skipped", emptyList()),
        warnings = emptyList(),
        stageVersions = emptyList(),
        schemaVersion = RecognitionSchemaVersions.PAGE_MANIFEST,
        originalPreserved = true,
    )

    /** 改代码前由旧 CLI ManifestJson.encode 输出的 1984 字节原文（SHA-256 5a20576e…558b4b）。 */
    private val richGolden = """
        {
          "schema_version": "recognition.page_manifest/1.0",
          "page_index": 2,
          "page_id": "p002",
          "preprocess_version": "v21-s1-0.2-r\"c\\x\n\t\u0001é",
          "render_dpi": 600.0,
          "source": {"file_hash": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", "width_px": 1200, "height_px": 1600, "dpi": null},
          "systems": [
            {"system_id": "p002-s01", "order": 1, "bbox_in_page": [64.0, 872.0, 4949.0, 7015.5], "crop_ref": "derived/v21-s1-0.2/p002/p002-s01.png", "crop_sha256": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", "crop_size_px": [4885, 577], "transform": {"offset_x": 64.0, "offset_y": 872.0, "scale_x": 1.0, "scale_y": 1.0, "rotation_deg": 0.0, "perspective": null}, "line_spacing_px": 30.25},
            {"system_id": "p002-s02", "order": 2, "bbox_in_page": [12.345679, 0.0, 1200.0, 1600.0], "crop_ref": "derived/\"quoted\"/p002/s02\\x.png", "crop_sha256": "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb", "crop_size_px": [1200, 1600], "transform": {"offset_x": -1.5, "offset_y": 2.25, "scale_x": 1.0, "scale_y": 1.0, "rotation_deg": -0.4, "perspective": [1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0]}, "line_spacing_px": 16.0}
          ],
          "no_staff": false,
          "quality": {"status": "pass", "checks": [
            {"name": "resolution", "status": "pass", "actual": "1200x1600", "expected": ">=600x800", "message": null},
            {"name": "contrast\t\"q\"", "status": "warn", "actual": "range=3", "expected": "range>=28", "message": "line1\nline2\r\\ \u0001 control"}
          ]},
          "warnings": ["已去斜 0.4°（小角度重采样，仅作用于派生裁图，原图像素未改）。", "quote \" slash \\ tab\t line\n next \u0001 control 中文"],
          "stage_versions": [
            {"name": "s1-page-geometry", "version": "v21-s1-0.2", "params_hash": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"},
            {"name": "s1-png-\"encoder\"\n", "version": "stored-deflate-png-1.0", "params_hash": null}
          ],
          "original_preserved": true
        }
    """.trimIndent() + "\n"

    /** 改代码前由旧 CLI ManifestJson.encode 输出的 461 字节空系统原文（SHA-256 63f45e75…b4957）。 */
    private val emptyGolden = """
        {
          "schema_version": "recognition.page_manifest/1.0",
          "page_index": 0,
          "page_id": "p000",
          "preprocess_version": "v21-s1-0.2",
          "render_dpi": 600.0,
          "source": {"file_hash": "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb", "width_px": 800, "height_px": 1200, "dpi": 300.5},
          "systems": [],
          "no_staff": true,
          "quality": {"status": "skipped", "checks": []},
          "warnings": [],
          "stage_versions": [],
          "original_preserved": true
        }
    """.trimIndent() + "\n"

    @Test
    fun coreEncoderMatchesPreChangeCliGoldenBytes() {
        assertEquals(richGolden, PageManifestJson.encode(rich))
        assertEquals(emptyGolden, PageManifestJson.encode(empty))
        assertEquals("5a20576e831a504493247bf281de70d73d449a81f4eed8865fbf9b2878558b4b", Sha256.hex(richGolden.encodeToByteArray()))
        assertEquals("63f45e75e7f80448705b10d03d9a42c1af6b22887708264f73efffa2a5fb4957", Sha256.hex(emptyGolden.encodeToByteArray()))
        assertEquals(1984, richGolden.encodeToByteArray().size)
        assertEquals(461, emptyGolden.encodeToByteArray().size)
    }

    @Test
    fun parseReturnsExactlyTheCanonicalizedManifestAndReencodesIdentically() {
        val parsedRich = PageManifestJson.parse(richGolden)
        val expectedRich = rich.copy(
            systems = rich.systems.mapIndexed { index, system ->
                if (index == 0) system
                else system.copy(
                    bboxInPage = BBox(12.345679, 0.0, 1200.0, 1600.0),
                    transform = system.transform.copy(scaleX = 1.0, scaleY = 1.0),
                )
            },
        )
        assertEquals(expectedRich, parsedRich)
        assertEquals(richGolden, PageManifestJson.encode(parsedRich))
        assertEquals(empty, PageManifestJson.parse(emptyGolden))
        assertEquals(emptyGolden, PageManifestJson.encode(PageManifestJson.parse(emptyGolden)))
    }

    @Test
    fun nonFiniteManifestNumbersAreRejectedByEncoder() {
        assertFailsWith<IllegalArgumentException> {
            PageManifestJson.encode(rich.copy(renderDpi = Double.NaN))
        }
        assertFailsWith<IllegalArgumentException> {
            PageManifestJson.encode(
                rich.copy(source = rich.source.copy(dpi = Double.POSITIVE_INFINITY)),
            )
        }
    }
}
