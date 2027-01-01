package com.skyagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The reply from the real smoke-test call, and the ways a reply can be wrong. Every case
 * here is a failure path the app has to name rather than swallow.
 */
class DecisionsClientTest {

    private val offered = (0..15).map { "e%02d".format(it) }.toSet()

    private val real = """{"answers":{"next_action":{"confidence":0.9973301136154242,"choice":"e04","probabilities":{"e10":0.0001674688461024969,"e05":0.00023564697492486396,"e04":0.9973301136154242,"e07":0.00010992368688908882,"e15":0.000168712476896436,"e02":0.0002295310238487944},"type":"choice"}},"usage":{"total_tokens":566,"total_input_tokens":566,"total_output_tokens":0}}"""

    @Test
    fun `a real answer is read as the winning option and its confidence`() {
        val out = DecisionsClient.parse(real, offered)
        assertTrue(out is DecisionsClient.Outcome.Picked)
        val picked = out as DecisionsClient.Outcome.Picked
        assertEquals("e04", picked.key)
        assertEquals(0.9973, picked.confidence, 0.0001)
        assertEquals(0.9973, picked.probabilities["e04"]!!, 0.0001)
    }

    // The Arabic responses, unmodified, from real calls: this is how he actually talks.
    private val arabicBattery = """{"answers":{"next_action":{"confidence":0.993737804106078,"choice":"e04","probabilities":{"e07":0.0002470847751028417,"e13":0.001224998149632714,"e15":0.0003909165626682342,"e04":0.993737804106078,"e00":0.00036457173266256284,"e08":0.0004305728836525551},"type":"choice"}},"usage":{"total_tokens":588,"total_input_tokens":588,"total_output_tokens":0}}"""

    private val arabicWifi = """{"answers":{"next_action":{"confidence":0.991322033768278,"choice":"e00","probabilities":{"e09":0.0005326711004283489,"e04":0.00039560299890688147,"e00":0.991322033768278,"e15":0.0010443386580082034},"type":"choice"}},"usage":{"total_tokens":588,"total_input_tokens":588,"total_output_tokens":0}}"""

    @Test
    fun `an Arabic goal about the battery comes back as the battery row`() {
        val out = DecisionsClient.parse(arabicBattery, offered) as DecisionsClient.Outcome.Picked
        assertEquals("e04", out.key)
        assertEquals(0.9937, out.confidence, 0.0001)
    }

    @Test
    fun `an Arabic goal naming Wi-Fi comes back as the row that contains it`() {
        val out = DecisionsClient.parse(arabicWifi, offered) as DecisionsClient.Outcome.Picked
        assertEquals("e00", out.key)
        assertEquals(0.9913, out.confidence, 0.0001)
    }

    @Test
    fun `an option we never sent is a failure, not a pick`() {
        val out = DecisionsClient.parse(real.replace("\"choice\":\"e04\"", "\"choice\":\"e99\""), offered)
        assertTrue(out is DecisionsClient.Outcome.Failed)
        // The wording is user copy and may be Arabic; what matters is that the failure names
        // the choice it refused, so the panel can say which option came back.
        assertTrue((out as DecisionsClient.Outcome.Failed).reason.contains("e99"))
    }

    @Test
    fun `a reply that is not JSON, or has no answer, is a failure`() {
        assertTrue(DecisionsClient.parse("<html>400</html>", offered) is DecisionsClient.Outcome.Failed)
        assertTrue(DecisionsClient.parse("""{"usage":{}}""", offered) is DecisionsClient.Outcome.Failed)
        assertTrue(DecisionsClient.parse("""{"answers":{"next_action":{"choice":"e04"}}}""", offered)
            is DecisionsClient.Outcome.Failed)
    }
}
