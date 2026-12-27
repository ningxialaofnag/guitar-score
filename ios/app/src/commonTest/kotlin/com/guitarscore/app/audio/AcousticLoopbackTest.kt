package com.guitarscore.app.audio

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AcousticLoopbackTest {
    @Test
    fun median_uses_middle_for_odd_and_average_for_even() {
        val odd = result(listOf(41.0, 33.0, 37.0))
        assertEquals(37.0, odd.medianRoundTripMillis)
        val even = result(listOf(40.0, 30.0, 50.0, 20.0))
        assertEquals(35.0, even.medianRoundTripMillis)
    }

    @Test
    fun empty_trials_have_no_median() {
        val none = result(emptyList())
        assertNull(none.medianRoundTripMillis)
        assertNull(none.medianTriggerMillis)
    }

    @Test
    fun unavailable_probe_explains_why_instead_of_claiming_zero() {
        val unavailable = unavailableAcousticLoopback("platform", "no hardware")
        assertEquals(0, unavailable.attempts)
        assertTrue(unavailable.roundTripMillis.isEmpty())
        assertNull(unavailable.medianRoundTripMillis)
        assertEquals("no hardware", unavailable.message)
    }

    @Test
    fun jvm_probe_is_explicitly_unavailable() {
        val probe = createAcousticLoopback()
        assertTrue(!probe.available)
        var captured: AcousticLoopbackResult? = null
        probe.run(5) { captured = it }
        assertEquals(0, captured?.attempts)
        assertTrue(captured?.message?.isNotBlank() == true)
    }

    private fun result(roundTrips: List<Double>) = AcousticLoopbackResult(
        platformName = "test",
        attempts = roundTrips.size,
        roundTripMillis = roundTrips,
        triggerMillis = emptyList(),
        failures = 0,
        outputVolume = null,
        message = "ok",
    )
}
