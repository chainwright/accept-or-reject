package live.automateai.aor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** r10 P0-2: the live fight must be one of the fights lane.js tested, or "won 5 of 5 tests" says nothing about it. */
class LiveSeedTest {
    @Test fun liveSeedIsOneOfTheLaneTestSeeds() {
        val lane = File("../arena/lane.js").readText()
        val seeds = Regex("""const SEEDS = \[([\d, ]+)]""").find(lane)!!.groupValues[1].split(",").map { it.trim().toInt() }
        assertEquals(seeds, Engine.TEST_SEEDS)
        (1..40).forEach { assertTrue(Engine.liveSeed(it) in seeds) }
        assertEquals(5, (1..5).map(Engine::liveSeed).toSet().size)   // five visitors in a row get five different tested fights
    }
}
