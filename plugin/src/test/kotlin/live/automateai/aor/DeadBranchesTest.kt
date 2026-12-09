package live.automateai.aor

import org.junit.Assert.assertEquals
import org.junit.Test

class DeadBranchesTest {
    private val bot = listOf(
        "function move(me, enemy) {",
        "  return (",
        "    me.near && enemy.cooldown < 1 ? 'shield' : // Shield first.",
        "    me.near && me.cooldown < 1 ? 'attack' : // Attack when ready.",
        "    me.near  &&  enemy.cooldown < 1 ? 'dodge' : // dead: same condition as line 2",
        "    me.near && me.cooldown < 1 ? 'attack' : // dead copy, other comment",
        "    me.near ? 'attack' :",
        "    'forward'",
        "  );",
        "}")

    @Test fun dropsLowerCopiesOfACondition() {
        val (t, _) = DeadBranches.prune(bot.joinToString("\n"), null)
        assertEquals(bot.filterIndexed { i, _ -> i != 4 && i != 5 }, t.split("\n"))
    }

    @Test fun keepsTheVisitorsLineAndMovesItsIndex() {
        // the visitor's line is the dead copy at 5: it stays, and the copy at 4 above it goes, so it moves to 4
        val (t, at) = DeadBranches.prune(bot.joinToString("\n"), 5)
        assertEquals(4, at); assertEquals(bot[5], t.split("\n")[4])
    }

    @Test fun cleanCodeIsUntouched() {
        val clean = bot.filterIndexed { i, _ -> i != 4 && i != 5 }.joinToString("\n")
        assertEquals(clean to 3, DeadBranches.prune(clean, 3))
    }
}
