package live.automateai.aor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Film review r11 (12 P1-1): the film take holds the wall view's empty name cell 2.6 s (-Daor.wallStampMs=2600), so the camera
 *  push and settle run over really empty frames; the booth keeps 1.0 s. */
class WallStampTest {
    @Test fun unsetOrJunkKeepsTheBoothsOneSecond() {
        assertEquals(1000, WallView.stampFrom(null))
        assertEquals(1000, WallView.stampFrom(""))
        assertEquals(1000, WallView.stampFrom("2.6s"))
    }

    @Test fun theFilmValueAndTheClamp() {
        assertEquals(2600, WallView.stampFrom("2600"))
        assertEquals(2600, WallView.stampFrom(" 2600 "))
        assertEquals(500, WallView.stampFrom("100"))
        assertEquals(4000, WallView.stampFrom("9000"))
    }

    /** the filled name must stay ≥2.0 s before the wall ends, at the longest stamp the clamp allows */
    @Test fun theFilledNameStaysTwoSecondsAtAnyStamp() {
        for (v in listOf("500", "1000", "2600", "4000", "99999")) {
            val filled = WallView.HOLD_MS - WallView.stampFrom(v)
            assertTrue("stamp $v leaves the filled name $filled ms", filled >= 2000)
        }
    }

    /** the property is read in WallView's own init, as the IDE reads it: a fresh JVM (the 20.12 FilmScript init lesson) */
    @Test fun thePropertyReachesTheWallInAFreshJvm() {
        val java = java.io.File(System.getProperty("java.home"), "bin/java").path
        fun run(vararg props: String): String {
            val p = ProcessBuilder(listOf(java, "-cp", System.getProperty("java.class.path")) + props + WallStampProbe::class.java.name)
                .redirectErrorStream(true).start()
            return p.inputStream.bufferedReader().readText().also { p.waitFor() }.trim()
        }
        assertEquals("2600", run("-Daor.wallStampMs=2600"))
        assertEquals("1000", run())
    }
}

object WallStampProbe {
    @JvmStatic fun main(args: Array<String>) = print(WallView.stampMs)
}
