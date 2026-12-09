package live.automateai.aor

import org.junit.Assert.assertTrue
import org.junit.Test

/** ADV-WOW-8: the three sounds are short and quiet (about −12 dB), and never clip. */
class SfxTest {
    private fun peak(b: ByteArray) = (0 until b.size / 2).maxOf { i -> kotlin.math.abs(((b[2 * i + 1].toInt() shl 8) or (b[2 * i].toInt() and 0xFF)).toShort().toInt()) } / 32767.0

    @Test fun shortQuietNoClipping() {
        for ((name, pcm, maxS) in listOf(Triple("hit", Sfx.hit(), 0.2), Triple("clang", Sfx.clang(), 0.4), Triple("ko", Sfx.ko(), 1.0))) {
            val secs = pcm.size / 2 / 22050.0
            assertTrue("$name lasts $secs s", secs in 0.05..maxS)
            val p = peak(pcm)
            assertTrue("$name peak $p", p in 0.05..0.26)   // GAIN 0.25 ≈ −12 dB, never above
        }
    }
}
