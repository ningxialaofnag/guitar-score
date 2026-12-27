package com.guitarscore.tools.omrcorpus

import com.guitarscore.core.omr.homr.HomrDtype
import com.guitarscore.core.omr.homr.HomrFloatTensor
import com.guitarscore.core.omr.homr.HomrOnnxModels
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * P2 M1b smoke test of the JVM adapter used for homr port parity. Requires the homr venv
 * models (not in git); silently returns when they are absent.
 */
class HomrOnnxRuntimeTest {
    private fun homrPackageDir(): File? {
        val base = System.getenv("HOMR_MODELS_DIR")
            ?: File(System.getProperty("user.home"), ".cache/homr-venv/lib/python3.12/site-packages/homr").path
        return File(base).takeIf { it.isDirectory }
    }

    @Test
    fun runsSegnetWithNamedFloatTensor() {
        val dir = homrPackageDir() ?: return
        val segnet = File(dir, "segmentation").listFiles()?.firstOrNull {
            it.name.startsWith("segnet_308-") && it.name.endsWith(".onnx") && !it.name.endsWith("_fp16.onnx")
        } ?: return
        val session = JvmHomrOnnxSession.open(segnet.toPath(), intraOpThreads = 2)
        try {
            val input = session.inputInfos.first { it.name == HomrOnnxModels.SEGNET_INPUT }
            assertEquals(HomrDtype.FLOAT32, input.dtype)
            assertEquals(listOf(3L, 320L, 320L), input.shape.drop(1))
            val output = session.outputInfos.first { it.name == HomrOnnxModels.SEGNET_OUTPUT }
            assertEquals(HomrDtype.FLOAT32, output.dtype)
            assertEquals(listOf(6L, 320L, 320L), output.shape.drop(1))
            val result = session.run(
                mapOf(HomrOnnxModels.SEGNET_INPUT to HomrFloatTensor(longArrayOf(1, 3, 320, 320), FloatArray(3 * 320 * 320))),
            )
            val tensor = result.getValue(HomrOnnxModels.SEGNET_OUTPUT) as HomrFloatTensor
            assertEquals(listOf(1L, 6L, 320L, 320L), tensor.shape.toList())
            assertEquals(6 * 320 * 320, tensor.data.size)
            assertTrue(tensor.data.all { it.isFinite() })
        } finally {
            session.close()
        }
    }
}
