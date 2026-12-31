package app.sounddownloader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressMeterTest {
    private var now = 0L

    @Test
    fun percentAndRemainingTime() {
        val meter = ProgressMeter(listOf(ProgressMeter.Part("a", 1000), ProgressMeter.Part("b", 1000), ProgressMeter.Part("c", 2000))) { now }
        assertEquals(0f, meter.percent(), 0.01f)
        assertNull(meter.remaining())
        now = 1000 // one second to open the page
        meter.transfer("a", 0, 1000)
        now = 3000 // two seconds for 1000 bytes
        meter.transfer("a", 1000, 1000)
        meter.finish("a")
        assertEquals(25f, meter.percent(), 0.01f)
        assertEquals(3000L, meter.elapsed())
        // 3000 bytes at 500 bytes/s plus one second for each of the two remaining sounds
        assertEquals(8000L, meter.remaining())
        meter.finish("b")
        meter.finish("c")
        assertEquals(100f, meter.percent(), 0.01f)
        assertEquals(0L, meter.remaining())
    }

    @Test
    fun neverRunsBackwards() {
        val meter = ProgressMeter(listOf(ProgressMeter.Part("a", 100), ProgressMeter.Part("b", 100))) { now }
        meter.transfer("a", 0, 100)
        meter.transfer("a", 100, 100)
        meter.finish("a")
        val before = meter.percent()
        meter.transfer("b", 0, 10_000) // turns out to be much larger than the list said
        assertTrue(meter.percent() >= before)
    }

    @Test
    fun unknownSizesUseTheAverage() {
        val meter = ProgressMeter(listOf(ProgressMeter.Part("a", 0), ProgressMeter.Part("b", 0))) { now }
        meter.finish("a")
        assertEquals(50f, meter.percent(), 0.01f)
    }
}
