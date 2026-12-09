package live.automateai.aor

import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.Clip
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Three short synthesized sounds for the fight (review r8 ADV-WOW-8: "no sound"): a hit, a shield clang and the KO sting.
 * Made from sine waves and noise at start-up, no audio files, played at about −12 dB so the booth is not loud.
 * The staff key M mutes them for the day; -Daor.sound=off starts muted. No sound device, any failure: silence, never an error.
 */
object Sfx {
    private const val RATE = 22_050f
    private const val GAIN = 0.25   // ≈ −12 dB of full scale
    @Volatile var muted = System.getProperty("aor.sound") == "off"

    enum class Kind { HIT, CLANG, KO }

    private val pcm: Map<Kind, ByteArray> by lazy { mapOf(Kind.HIT to hit(), Kind.CLANG to clang(), Kind.KO to ko()) }
    private val clips = HashMap<Kind, Clip>()

    fun play(k: Kind) {
        if (muted) return
        runCatching {
            val c = synchronized(clips) {
                clips.getOrPut(k) { AudioSystem.getClip().apply { open(AudioFormat(RATE, 16, 1, true, false), pcm.getValue(k), 0, pcm.getValue(k).size) } }
            }
            c.stop(); c.framePosition = 0; c.start()
            if (!told) { told = true; com.intellij.openapi.diagnostic.Logger.getInstance(Sfx::class.java).warn("AOR sound: playing $k on ${c.format}") }
        }.onFailure { if (!told) { told = true; com.intellij.openapi.diagnostic.Logger.getInstance(Sfx::class.java).warn("AOR sound: off, ${it.message}") } }
    }
    @Volatile private var told = false

    fun toggle(): Boolean { muted = !muted; return muted }

    // ---- synthesis: 16-bit little-endian mono ----
    private fun render(seconds: Double, f: (t: Double) -> Double): ByteArray {
        val n = (seconds * RATE).toInt(); val out = ByteArray(n * 2)
        val raw = DoubleArray(n) { f(it / RATE.toDouble()) }
        val peak = raw.maxOf { kotlin.math.abs(it) }.coerceAtLeast(1e-9)   // each sound peaks at exactly GAIN, never above
        for (i in 0 until n) {
            val v = (raw[i] / peak * GAIN).coerceIn(-1.0, 1.0)
            val s = (v * Short.MAX_VALUE).toInt()
            out[2 * i] = (s and 0xFF).toByte(); out[2 * i + 1] = (s shr 8 and 0xFF).toByte()
        }
        return out
    }
    private val rnd = java.util.Random(7)
    private fun noise() = rnd.nextDouble() * 2 - 1

    /** a dull thump: a falling 160→60 Hz sine with a short noise click on top */
    internal fun hit() = render(0.16) { t -> val f = 60 + 100 * exp(-t * 30); sin(2 * PI * f * t) * exp(-t * 22) + noise() * exp(-t * 90) * 0.6 }
    /** a metal clang: three inharmonic partials ringing out */
    internal fun clang() = render(0.32) { t -> (sin(2 * PI * 820 * t) + 0.6 * sin(2 * PI * 1310 * t) + 0.4 * sin(2 * PI * 2170 * t)) / 2.0 * exp(-t * 11) }
    /** the KO sting: a low boom, then a short falling tone */
    internal fun ko() = render(0.9) { t -> sin(2 * PI * (48 + 40 * exp(-t * 8)) * t) * exp(-t * 4) + 0.5 * sin(2 * PI * (440 - 200 * t) * t) * exp(-t * 3) * (if (t > 0.12) 1.0 else 0.0) }
}
