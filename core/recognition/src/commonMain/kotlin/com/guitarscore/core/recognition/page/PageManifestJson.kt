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
import com.guitarscore.core.recognition.identify.RJson

/**
 * 页包内原始 `manifest.json` 的严格只读解析（匹配冻结 `page-manifest.schema.json`）。
 * 不重新序列化、不修补；调用方必须把原始文本原样作为包内 manifest.json。
 */
internal object PageManifestJson {
    private val ROOT = setOf(
        "schema_version", "page_index", "page_id", "preprocess_version", "render_dpi", "source",
        "systems", "no_staff", "quality", "warnings", "stage_versions", "original_preserved",
    )
    private val SOURCE = setOf("file_hash", "width_px", "height_px", "dpi")
    private val SYSTEM = setOf(
        "system_id", "order", "bbox_in_page", "crop_ref", "crop_sha256", "crop_size_px",
        "transform", "line_spacing_px",
    )
    private val TRANSFORM = setOf("offset_x", "offset_y", "scale_x", "scale_y", "rotation_deg", "perspective")
    private val QUALITY = setOf("status", "checks")
    private val CHECK = setOf("name", "status", "actual", "expected", "message")
    private val STAGE = setOf("name", "version", "params_hash")

    fun parse(text: String): PageManifest {
        val root = PageJsonRead.obj(PageJsonRead.parse(text), "$", ROOT)
        val version = PageJsonRead.stringField(root, "schema_version", "$")
        if (version != RecognitionSchemaVersions.PAGE_MANIFEST) {
            PageJsonRead.fail("$.schema_version", "不支持的值 '$version'")
        }
        val pageIndex = PageJsonRead.integerField(root, "page_index", "$", 0)
        val pageId = PageJsonRead.stringField(root, "page_id", "$")
        if (!PageCanonical.PAGE_ID.matches(pageId)) PageJsonRead.fail("$.page_id", "应为 pNNN")
        val preprocessVersion = PageJsonRead.stringField(root, "preprocess_version", "$", nonEmpty = true)
        val renderDpi = PageJsonRead.numberField(root, "render_dpi", "$")
        if (!(renderDpi > 0.0)) PageJsonRead.fail("$.render_dpi", "必须为正")

        val source = PageJsonRead.obj(root.getValue("source"), "$.source", SOURCE)
        val sourceInfo = SourceInfo(
            fileHash = PageJsonRead.hex64Field(source, "file_hash", "$.source"),
            widthPx = PageJsonRead.integerField(source, "width_px", "$.source", 1),
            heightPx = PageJsonRead.integerField(source, "height_px", "$.source", 1),
            dpi = PageJsonRead.nullableNumberField(source, "dpi", "$.source")?.also {
                if (!(it > 0.0)) PageJsonRead.fail("$.source.dpi", "必须为正")
            },
        )

        val systems = PageJsonRead.array(root.getValue("systems"), "$.systems").mapIndexed { i, raw ->
            val path = "$.systems[$i]"
            val m = PageJsonRead.obj(raw, path, SYSTEM)
            val systemId = PageJsonRead.stringField(m, "system_id", path)
            if (!PageCanonical.SYSTEM_ID.matches(systemId)) PageJsonRead.fail("$path.system_id", "应为 pNNN-sNN")
            val cropRef = PageJsonRead.stringField(m, "crop_ref", path, nonEmpty = true)
            val cropSize = PageJsonRead.array(m.getValue("crop_size_px"), "$path.crop_size_px")
            if (cropSize.size != 2) PageJsonRead.fail("$path.crop_size_px", "必须恰有两个正整数")
            val cropW = PageJsonRead.integer(cropSize[0], "$path.crop_size_px[0]", 1)
            val cropH = PageJsonRead.integer(cropSize[1], "$path.crop_size_px[1]", 1)
            val lineSpacing = PageJsonRead.numberField(m, "line_spacing_px", path)
            if (!(lineSpacing > 0.0)) PageJsonRead.fail("$path.line_spacing_px", "必须为正")
            ManifestSystem(
                systemId = systemId,
                order = PageJsonRead.integerField(m, "order", path, 1),
                bboxInPage = PageJsonRead.box(m.getValue("bbox_in_page"), "$path.bbox_in_page"),
                cropRef = cropRef,
                cropSha256 = PageJsonRead.hex64Field(m, "crop_sha256", path),
                cropSizePx = listOf(cropW, cropH),
                transform = parseTransform(m.getValue("transform"), "$path.transform"),
                lineSpacingPx = lineSpacing,
            )
        }

        val noStaff = PageJsonRead.boolField(root, "no_staff", "$")
        val quality = parseQuality(root.getValue("quality"), "$.quality")
        val warnings = PageJsonRead.stringListField(root, "warnings", "$")
        val stageVersions = PageJsonRead.array(root.getValue("stage_versions"), "$.stage_versions").mapIndexed { i, raw ->
            val path = "$.stage_versions[$i]"
            val m = PageJsonRead.obj(raw, path, STAGE)
            StageVersion(
                name = PageJsonRead.stringField(m, "name", path, nonEmpty = true),
                version = PageJsonRead.stringField(m, "version", path, nonEmpty = true),
                paramsHash = PageJsonRead.nullableHex64Field(m, "params_hash", path),
            )
        }
        if (!PageJsonRead.boolField(root, "original_preserved", "$")) {
            PageJsonRead.fail("$.original_preserved", "必须为 true")
        }
        return PageManifest(
            pageIndex = pageIndex,
            pageId = pageId,
            preprocessVersion = preprocessVersion,
            renderDpi = renderDpi,
            source = sourceInfo,
            systems = systems,
            noStaff = noStaff,
            quality = quality,
            warnings = warnings,
            stageVersions = stageVersions,
        )
    }

    private fun parseTransform(raw: RJson, path: String): Transform {
        val m = PageJsonRead.obj(raw, path, TRANSFORM)
        val sx = PageJsonRead.numberField(m, "scale_x", path)
        val sy = PageJsonRead.numberField(m, "scale_y", path)
        if (!(sx > 0.0) || !(sy > 0.0)) PageJsonRead.fail(path, "scale 必须为正")
        val perspective = when (val v = m.getValue("perspective")) {
            RJson.Null -> null
            else -> {
                val items = PageJsonRead.array(v, "$path.perspective")
                if (items.size != 9) PageJsonRead.fail("$path.perspective", "必须恰有 9 个数")
                items.mapIndexed { i, x -> PageJsonRead.number(x, "$path.perspective[$i]") }
            }
        }
        return Transform(
            offsetX = PageJsonRead.numberField(m, "offset_x", path),
            offsetY = PageJsonRead.numberField(m, "offset_y", path),
            scaleX = sx,
            scaleY = sy,
            rotationDeg = PageJsonRead.numberField(m, "rotation_deg", path),
            perspective = perspective,
        )
    }

    private fun parseQuality(raw: RJson, path: String): PageQuality {
        val m = PageJsonRead.obj(raw, path, QUALITY)
        val status = PageJsonRead.enumField(m, "status", path, setOf("pass", "reject", "skipped"))
        val checks = PageJsonRead.array(m.getValue("checks"), "$path.checks").mapIndexed { i, item ->
            val p = "$path.checks[$i]"
            val c = PageJsonRead.obj(item, p, CHECK)
            PageQualityCheck(
                name = PageJsonRead.stringField(c, "name", p, nonEmpty = true),
                status = PageJsonRead.enumField(c, "status", p, setOf("pass", "warn", "fail")),
                actual = PageJsonRead.nullableStringField(c, "actual", p),
                expected = PageJsonRead.nullableStringField(c, "expected", p),
                message = PageJsonRead.nullableStringField(c, "message", p),
            )
        }
        return PageQuality(status, checks)
    }
}
