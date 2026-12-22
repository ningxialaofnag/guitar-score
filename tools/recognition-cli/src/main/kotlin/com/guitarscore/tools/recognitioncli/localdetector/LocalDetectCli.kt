package com.guitarscore.tools.recognitioncli.localdetector

import com.guitarscore.core.recognition.ModelProfile
import com.guitarscore.core.recognition.SystemRecognitionRequest
import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.ManifestSystem
import com.guitarscore.core.recognition.contracts.PageManifest
import com.guitarscore.core.recognition.contracts.PageQuality
import com.guitarscore.core.recognition.contracts.SourceInfo
import com.guitarscore.core.recognition.contracts.StageVersion
import com.guitarscore.core.recognition.contracts.Transform
import com.guitarscore.core.recognition.preprocess.GrayPage
import com.guitarscore.core.recognition.preprocess.GrayPng
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO

private data class LocalDetectArgs(
    val manifest: Path,
    val s1Dir: Path,
    val lock: Path,
    val workerCommand: List<String>,
    val systems: Set<String>,
    val outDir: Path?,
    val timeoutMs: Long,
)

private const val LOCAL_DETECT_USAGE =
    "recognition-cli local-detect --manifest <PageManifest.json> --s1-dir <S1目录> " +
        "--lock <identity.json> --worker <worker可执行文件> [--worker-arg <参数>]... " +
        "[--system <pNNN-sNN>]... [--out-dir <严格LineResult输出目录>] [--timeout-ms <毫秒>]"

/**
 * 宿主验收入口：真实 S1 manifest/裁图 → 受管本机 worker → 冻结 LineResult。
 * 仅 JVM 宿主，不是产品三端入口，不改变产品识别开关。
 */
fun runLocalDetect(rawArgs: Array<String>) {
    var manifestPath: Path? = null
    var s1Dir: Path? = null
    var lock: Path? = null
    var worker: String? = null
    val workerArgs = mutableListOf<String>()
    val wanted = linkedSetOf<String>()
    var outDir: Path? = null
    var timeoutMs = ProcessLocalDetectorTransport.DEFAULT_TIMEOUT_MS
    var i = 0
    while (i < rawArgs.size) {
        fun next(flag: String): String = rawArgs.getOrNull(++i)
            ?: error("缺少 $flag 的值\n$LOCAL_DETECT_USAGE")
        when (val a = rawArgs[i]) {
            "--manifest" -> manifestPath = Path.of(next(a)).toAbsolutePath().normalize()
            "--s1-dir" -> s1Dir = Path.of(next(a)).toAbsolutePath().normalize()
            "--lock" -> lock = Path.of(next(a)).toAbsolutePath().normalize()
            "--worker" -> worker = next(a)
            "--worker-arg" -> workerArgs += next(a)
            "--system" -> wanted += next(a)
            "--out-dir" -> outDir = Path.of(next(a)).toAbsolutePath().normalize()
            "--timeout-ms" -> timeoutMs = next(a).toLongOrNull()?.takeIf { it > 0 }
                ?: error("--timeout-ms 必须是正整数")
            "--help", "-h" -> { println(LOCAL_DETECT_USAGE); return }
            else -> error("未知参数 $a\n$LOCAL_DETECT_USAGE")
        }
        i++
    }
    val args = LocalDetectArgs(
        manifest = manifestPath ?: error("缺少 --manifest\n$LOCAL_DETECT_USAGE"),
        s1Dir = s1Dir ?: error("缺少 --s1-dir\n$LOCAL_DETECT_USAGE"),
        lock = lock ?: error("缺少 --lock\n$LOCAL_DETECT_USAGE"),
        workerCommand = listOf(worker ?: error("缺少 --worker\n$LOCAL_DETECT_USAGE")) + workerArgs,
        systems = wanted,
        outDir = outDir,
        timeoutMs = timeoutMs,
    )
    if (!Files.isDirectory(args.s1Dir)) error("--s1-dir 不是目录：${args.s1Dir}")
    if (!Files.isRegularFile(args.manifest)) error("--manifest 不存在：${args.manifest}")
    val expected = parseIdentityLock(Files.readString(args.lock, Charsets.UTF_8))
    val pageManifest = parsePageManifest(Files.readString(args.manifest, Charsets.UTF_8))
    val selected = pageManifest.systems.filter { args.systems.isEmpty() || it.systemId in args.systems }
    if (selected.isEmpty()) error("所选系统不在 manifest 中")
    if (args.systems.isNotEmpty() && selected.size != args.systems.size) error("部分 --system 不在 manifest 中")
    val workDir = Files.createTempDirectory("recognition-local-detect-jvm-")
    ProcessLocalDetectorTransport(
        args.workerCommand, workDir, args.timeoutMs,
    ).use { transport ->
        LocalDetectorSystemRecognizer(expected, transport).use { recognizer ->
            args.outDir?.let { Files.createDirectories(it) }
            val rows = mutableListOf<HJson>()
            for (system in selected) {
                val crop = readGrayCropUnder(args.s1Dir, system)
                val request = SystemRecognitionRequest(
                    manifest = pageManifest,
                    system = system,
                    crop = crop,
                    inherited = null,
                    // SystemRecognitionRequest 是公共接口必填的 LLM 档案字段；本机识别器不读取它，
                    // 返回值绑定的是已握手锁定的 worker 身份，不用此占位改写模型事实。
                    model = ModelProfile(
                        modelId = expected.modelId,
                        modelVersion = expected.modelVersion,
                        promptVersion = expected.promptVersion,
                        promptHash = expected.sourceSha256,
                        reasoningEffort = "not_applicable",
                        paramsHash = expected.paramsHash,
                    ),
                )
                val recognition = recognizer.recognizeLocalDetailed(request)
                args.outDir?.let { dir ->
                    Files.writeString(dir.resolve("${system.systemId}.json"), recognition.lineResultJson, Charsets.UTF_8)
                }
                val result = recognition.result
                rows += HostJson.obj(
                    "system_id" to HostJson.str(result.systemId),
                    "events" to HostJson.num(result.measures.sumOf { it.events.size }.toLong()),
                    "measures" to HostJson.num(result.measures.size.toLong()),
                    "uncertainties" to HostJson.num(result.uncertainties.size.toLong()),
                    "cache_key" to HostJson.str(recognizer.cacheKeyFor(request)),
                    "result_sha256" to HostJson.str(recognition.lineResultJson.sha256Hex()),
                )
            }
            val summary = HostJson.obj(
                "protocol_version" to HostJson.str(expected.protocolVersion),
                "model_id" to HostJson.str(expected.modelId),
                "model_version" to HostJson.str(expected.modelVersion),
                "prompt_version" to HostJson.str(expected.promptVersion),
                "source_sha256" to HostJson.str(expected.sourceSha256),
                "weights_sha256" to HostJson.str(expected.weightsSha256),
                "params_hash" to HostJson.str(expected.paramsHash),
                "device" to HostJson.str(expected.device),
                "systems_recognized" to HostJson.num(rows.size.toLong()),
                "cache_size" to HostJson.num(recognizer.cacheSize().toLong()),
                "systems" to HJson.Arr(rows),
            )
            println(HostJson.stringify(summary))
        }
    }
}

internal fun parseIdentityLock(text: String): LocalDetectorIdentity {
    return try {
        LocalDetectorIdentity.parse(HostJson.parse(text), "$")
    } catch (e: HJsonException) {
        throw LocalDetectorProtocolException("身份锁文件不合格：${e.message}", e)
    } catch (e: IllegalArgumentException) {
        throw LocalDetectorProtocolException("身份锁文件字段不合格：${e.message}", e)
    }
}

private fun parsePageManifest(text: String): PageManifest {
    try {
        val root = HostJson.asObj(HostJson.parse(text, maxChars = 16_000_000), "$")
        fun obj(name: String): HJson.Obj =
            HostJson.asObj(root.fields[name] ?: throw HJsonException("$.$name 缺失"), "$.$name")
        fun str(o: HJson.Obj, key: String, path: String): String =
            HostJson.asStr(o.fields[key] ?: throw HJsonException("$path.$key 缺失"), "$path.$key")
        fun strOrNull(o: HJson.Obj, key: String, path: String): String? =
            when (val v = o.fields[key] ?: throw HJsonException("$path.$key 缺失")) {
                HJson.Null -> null
                is HJson.Str -> v.value
                else -> throw HJsonException("$path.$key 应为字符串或 null")
            }
        fun num(o: HJson.Obj, key: String, path: String): Double =
            (o.fields[key] as? HJson.Num)?.value ?: throw HJsonException("$path.$key 应为数字")
        fun int(o: HJson.Obj, key: String, path: String): Int {
            val d = num(o, key, path)
            if (d != d.toInt().toDouble()) throw HJsonException("$path.$key 应为整数")
            return d.toInt()
        }
        fun bool(o: HJson.Obj, key: String, path: String): Boolean =
            (o.fields[key] as? HJson.Bool)?.value ?: throw HJsonException("$path.$key 应为布尔")
        fun strings(o: HJson.Obj, key: String, path: String): List<String> =
            when (val v = o.fields[key] ?: throw HJsonException("$path.$key 缺失")) {
                is HJson.Arr -> v.items.mapIndexed { i, x -> HostJson.asStr(x, "$path.$key[$i]") }
                else -> throw HJsonException("$path.$key 应为数组")
            }
        val source = obj("source")
        val sourceDpi = when (val v = source.fields["dpi"] ?: throw HJsonException("$.source.dpi 缺失")) {
            HJson.Null -> null
            is HJson.Num -> v.value
            else -> throw HJsonException("$.source.dpi 应为数字或 null")
        }
        val quality = obj("quality")
        val systemsValue = root.fields["systems"] as? HJson.Arr
            ?: throw HJsonException("$.systems 应为数组")
        val systems = systemsValue.items.mapIndexed { idx, value ->
            val path = "$.systems[$idx]"
            val s = HostJson.asObj(value, path)
            val size = s.fields["crop_size_px"] as? HJson.Arr
                ?: throw HJsonException("$path.crop_size_px 应为数组")
            val bbox = s.fields["bbox_in_page"] as? HJson.Arr
                ?: throw HJsonException("$path.bbox_in_page 应为数组")
            fun arrNums(a: HJson.Arr, p: String): List<Double> = a.items.mapIndexed { i, x ->
                (x as? HJson.Num)?.value ?: throw HJsonException("$p[$i] 应为数字")
            }
            val b = arrNums(bbox, "$path.bbox_in_page")
            if (b.size != 4) throw HJsonException("$path.bbox_in_page 应有 4 个数")
            val t = HostJson.asObj(s.fields["transform"] ?: throw HJsonException("$path.transform 缺失"), "$path.transform")
            val perspective = when (val p = t.fields["perspective"] ?: throw HJsonException("$path.transform.perspective 缺失")) {
                HJson.Null -> null
                is HJson.Arr -> arrNums(p, "$path.transform.perspective").also {
                    if (it.size != 9) throw HJsonException("$path.transform.perspective 应有 9 个数")
                }
                else -> throw HJsonException("$path.transform.perspective 应为数组或 null")
            }
            val sizes = arrNums(size, "$path.crop_size_px")
            if (sizes.size != 2 || sizes.any { it != it.toInt().toDouble() }) {
                throw HJsonException("$path.crop_size_px 应为两个整数")
            }
            ManifestSystem(
                systemId = str(s, "system_id", path),
                order = int(s, "order", path),
                bboxInPage = BBox(b[0], b[1], b[2], b[3]),
                cropRef = str(s, "crop_ref", path),
                cropSha256 = str(s, "crop_sha256", path),
                cropSizePx = listOf(sizes[0].toInt(), sizes[1].toInt()),
                transform = Transform(
                    offsetX = num(t, "offset_x", "$path.transform"),
                    offsetY = num(t, "offset_y", "$path.transform"),
                    scaleX = num(t, "scale_x", "$path.transform"),
                    scaleY = num(t, "scale_y", "$path.transform"),
                    rotationDeg = num(t, "rotation_deg", "$path.transform"),
                    perspective = perspective,
                ),
                lineSpacingPx = num(s, "line_spacing_px", path),
            )
        }
        val stageVersions = (root.fields["stage_versions"] as? HJson.Arr)?.items?.mapIndexed { idx, v ->
            val p = "$.stage_versions[$idx]"
            val o = HostJson.asObj(v, p)
            StageVersion(
                name = str(o, "name", p),
                version = str(o, "version", p),
                paramsHash = strOrNull(o, "params_hash", p),
            )
        } ?: emptyList()
        return PageManifest(
            pageIndex = int(root, "page_index", "$"),
            pageId = str(root, "page_id", "$"),
            preprocessVersion = str(root, "preprocess_version", "$"),
            renderDpi = num(root, "render_dpi", "$"),
            source = SourceInfo(
                fileHash = str(source, "file_hash", "$.source"),
                widthPx = int(source, "width_px", "$.source"),
                heightPx = int(source, "height_px", "$.source"),
                dpi = sourceDpi,
            ),
            systems = systems,
            noStaff = bool(root, "no_staff", "$"),
            quality = PageQuality(str(quality, "status", "$.quality"), emptyList()),
            warnings = strings(root, "warnings", "$"),
            stageVersions = stageVersions,
            schemaVersion = str(root, "schema_version", "$"),
            originalPreserved = bool(root, "original_preserved", "$"),
        )
    } catch (e: HJsonException) {
        throw LocalDetectorProtocolException("PageManifest 不合格：${e.message}", e)
    } catch (e: IllegalArgumentException) {
        throw LocalDetectorProtocolException("PageManifest 字段不合格：${e.message}", e)
    }
}

private fun readGrayCropUnder(s1Dir: Path, system: ManifestSystem): GrayPage {
    val path = s1Dir.resolve(system.cropRef).normalize()
    if (!path.startsWith(s1Dir) || !Files.isRegularFile(path)) {
        throw LocalDetectorRejectedException("CROP_NOT_FOUND", false, "找不到系统 ${system.systemId} 的裁图")
    }
    val bytes = Files.readAllBytes(path)
    if (bytes.sha256Hex() != system.cropSha256) {
        throw LocalDetectorRejectedException("CROP_SHA_MISMATCH", false, "系统 ${system.systemId} 的裁图文件 SHA-256 与 manifest 不一致")
    }
    val image: BufferedImage = ImageIO.read(path.toFile())
        ?: throw LocalDetectorRejectedException("CROP_DECODE_FAILED", false, "系统 ${system.systemId} 的裁图无法解码")
    if (image.raster.numBands != 1 || image.raster.getSampleModel().dataType != java.awt.image.DataBuffer.TYPE_BYTE) {
        throw LocalDetectorRejectedException("CROP_DECODE_FAILED", false, "系统 ${system.systemId} 的裁图不是 8-bit 单通道灰度 PNG")
    }
    val w = image.width
    val h = image.height
    if (w != system.cropSizePx[0] || h != system.cropSizePx[1]) {
        throw LocalDetectorRejectedException("CROP_SIZE_MISMATCH", false, "系统 ${system.systemId} 的裁图尺寸与 manifest 不一致")
    }
    val pixels = ByteArray(w * h)
    for (y in 0 until h) for (x in 0 until w) {
        pixels[y * w + x] = image.raster.getSample(x, y, 0).toByte()
    }
    val page = GrayPage(w, h, pixels)
    if (GrayPng.encode(page).sha256Hex() != system.cropSha256) {
        throw LocalDetectorRejectedException("CROP_ENCODE_NOT_CANONICAL", false, "系统 ${system.systemId} 的 S1 裁图不能按规范 GrayPng 复现同一 SHA-256")
    }
    return page
}
