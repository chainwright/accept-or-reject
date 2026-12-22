package live.automateai.aor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HabitCopyTest {
    @Test fun becauseLineFromThePickedTag() {
        assertEquals("beat KAI's habit · when KAI swings, you shield", HabitCopy.because("KAI", "WHEN {who} SWINGS: YOU SHIELD", true))
        assertEquals("LEO's habit held · when LEO steps in, you back off", HabitCopy.because("LEO", "WHEN {who} STEPS IN: YOU BACK OFF", false))
        assertNull(HabitCopy.because("KAI", null, true))   // no tag: the old result line stays
    }

    @Test fun visitorCardLabelFromThePickedTag() {
        assertEquals("A · YOU SHIELD WHEN KAI SWINGS", HabitCopy.label("A", "WHEN KAI SWINGS: YOU SHIELD"))
        assertEquals("B · YOU BACK OFF WHEN LEO STEPS IN", HabitCopy.label("B", "WHEN LEO STEPS IN: YOU BACK OFF"))
        assertNull(HabitCopy.label("A", null)); assertNull(HabitCopy.label("A", "something else"))
        // the outcome hands it to the visitor card; without a tag the old "ACCEPTED A · REJECTED B" stays
        val o = Outcome(3, "LEO", "A", "Shield when near.", "me.near ? 'shield' :", "won", 0, 102, "KAI", 0, 0, "10.5", "", "", habitTag = "WHEN KAI SWINGS: YOU SHIELD")
        assertEquals("A · YOU SHIELD WHEN KAI SWINGS", o.pickCard().label)
        assertNull(Outcome(3, "LEO", "A", "Shield when near.", "me.near ? 'shield' :", "won", 0, 102, "KAI", 0, 0, "10.5", "", "").pickCard().label)
    }

    @Test fun cardReadCodeIsTwoLettersAndRidesInTheLink() {
        assertEquals("as", HabitCopy.code("WHEN KAI SWINGS: YOU SHIELD"))
        assertEquals("fr", HabitCopy.code("WHEN STEPS IN STEPS IN: YOU BACK OFF"))   // a tag-like name does not confuse the verb
        assertEquals("", HabitCopy.code("")); assertEquals("", HabitCopy.code("WHEN KAI SWINGS: YOU JUMP"))
        val o = Outcome(3, "LEO", "A", "Shield when near.", "me.near ? 'shield' :", "won", 0, 102, "KAI", 0, 0, "10.5", "", "", habitTag = "WHEN KAI SWINGS: YOU SHIELD")
        val u = o.cardUrl()
        assertTrue(u, u.contains("&a=as&")); assertTrue(u.toByteArray().size <= Qr.MAX_URL)
        assertTrue(!Outcome(3, "LEO", "A", "x", "me.near ? 'shield' :", "won", 0, 102, "KAI", 0, 0, "10.5", "", "").cardUrl().contains("&a="))
    }

    @Test fun aLoserIsToldTheReadThatWins() {
        assertEquals("winning read: dodge when kai can hit · 5/5 in tests",
            HabitCopy.lesson("KAI", 1.0, "{who} CAN HIT|DODGE", "WHEN {who} SWINGS: YOU DODGE"))
        assertEquals("winning read: when kai swings, you shield · 4/5 in tests", HabitCopy.lesson("KAI", 0.8, null, "WHEN {who} SWINGS: YOU SHIELD"))
        assertEquals("winning read: swing any time up close · 5/5 in tests", HabitCopy.lesson("KAI", 1.0, "ANY TIME UP CLOSE|SWING", null))
        // the other change did not win either, or nothing to say: no lesson
        assertEquals(null, HabitCopy.lesson("KAI", 0.4, "{who} CAN HIT|DODGE", null))
        assertEquals(null, HabitCopy.lesson("KAI", 1.0, null, null))
    }

    @Test fun aPairThatDecidesNothingSaysSo() {
        assertEquals("both tried 5× on BEN", HabitCopy.stake("BEN", true, 0.0, 1.0))
        assertEquals("BEN beat both in tests · a tough one", HabitCopy.stake("BEN", false, 0.0, 0.0))
        assertEquals("both beat BEN in tests", HabitCopy.stake("BEN", false, 1.0, 0.8))
        assertEquals("both tried 5× on BEN", HabitCopy.stake("BEN", false, null, null))
        assertEquals("both tried 5× on BEN", HabitCopy.stake("BEN", false, 0.4, null))
        assertEquals("both tried 5× on BEN", HabitCopy.stake("BEN", false, null, 0.4))
        // thresholds: 0.2 is not below 0.2, 0.8 is a win
        assertEquals("both did about the same in tests", HabitCopy.stake("BEN", false, 0.2, 0.2))
        assertEquals("both did about the same in tests", HabitCopy.stake("BEN", false, 0.0, 0.2))
        assertEquals("both did about the same in tests", HabitCopy.stake("BEN", false, 0.6, 0.8))
        assertEquals("both beat BEN in tests", HabitCopy.stake("BEN", false, 0.8, 0.8))
        // every other case with matters = false
        assertEquals("both did about the same in tests", HabitCopy.stake("BEN", false, 0.4, 0.4))
        // a deciding pair never hints which side won
        for (a in listOf(0.0, 0.2, 0.4, 0.8, 1.0)) for (b in listOf(0.0, 0.2, 0.4, 0.8, 1.0))
            assertEquals("both tried 5× on BEN", HabitCopy.stake("BEN", true, a, b))
        assertEquals("both tried 5× on BEN", HabitCopy.stake("BEN", true, null, 1.0))
    }

    @Test fun theSameLineFitsLikeTheLongestVariant() {
        val name = "MAXIMILIAN"
        val longest = listOf(HabitCopy.stake(name, false, 0.0, 0.0), HabitCopy.stake(name, false, 1.0, 1.0), HabitCopy.stake(name, true, 1.0, 0.0)).maxOf { it.length }
        assertTrue(HabitCopy.stake(name, false, 0.4, 0.4).length <= longest)
        assertTrue(HabitCopy.stake("A", false, 0.4, 0.4).length <= HabitCopy.stake("A", false, 0.0, 0.0).length)
    }

    @Test fun stepTwoNamesTheTwoMovesWhenTheyDiffer() {
        assertEquals("A DODGE OR B SWING", HabitCopy.stepTwo("{who} CAN HIT|DODGE", "YOU CAN HIT|SWING", null, null))
        assertEquals("A SHIELD OR B DODGE", HabitCopy.stepTwo(null, null, "WHEN {who} SWINGS: YOU SHIELD", "WHEN {who} SWINGS: YOU DODGE"))
        assertEquals("YOU ACCEPT ONE", HabitCopy.stepTwo("{who} CAN HIT|SWING", "YOU CAN HIT|SWING", null, null))
        assertEquals("YOU ACCEPT ONE", HabitCopy.stepTwo(null, null, null, null))
    }

    @Test fun theWinningReadFitsTheQrInThreeCharacters() {
        assertEquals("dk5", HabitCopy.lessonCode(1.0, "{who} CAN HIT|DODGE"))
        assertEquals("rc4", HabitCopy.lessonCode(0.8, "ANY TIME UP CLOSE|BACK OFF"))
        assertEquals("", HabitCopy.lessonCode(0.4, "{who} CAN HIT|DODGE"))
        assertEquals("dhk5", HabitCopy.lessonCode(1.0, "YOU'RE HURT & {who} CAN HIT|DODGE"))   // r10c K6: two conditions, two letters
        assertEquals("", HabitCopy.lessonCode(1.0, "YOU'RE HURT & {who} CAN HIT & YOU CAN DODGE|DODGE"))
        val o = Outcome(7, "MAY", "B", "Raise shield when close and the enemy cannot dodge, then strike when the champion is open.", "me.near && enemy.dodgeCooldown > 0 ? 'shield' :", "lost", 96, 0, "IVY", 3, 24, "9.8",
            "    me.near && me.cooldown < 1 ? 'attack' :", "").apply { lessonCode = "dk5" }
        val u = o.cardUrl()
        assertTrue(u, u.contains("&e=dk5&")); assertTrue("${u.toByteArray().size} bytes", u.toByteArray().size <= Qr.MAX_URL)
    }

    /** r10c 03 ADV-03-2: the title plate says the champion's lines in words */
    @Test fun aLineOfBotJsInWords() {
        assertEquals("DODGE WHEN THE ENEMY CAN HIT", HabitCopy.words("    me.near && enemy.cooldown < 1 ? 'dodge' :"))
        assertEquals("SWING ANY TIME UP CLOSE", HabitCopy.words("me.near ? 'attack' :"))
        assertEquals("SHIELD WHEN HURT & THE ENEMY IS ABOUT TO HIT", HabitCopy.words("me.near && me.hp < 40 && enemy.cooldown < 3 ? 'shield' : // KIM"))
        assertEquals("SWING WHEN THE ENEMY'S GUARD IS BROKEN", HabitCopy.words("me.near && enemy.guardBroken ? 'attack' :"))
        assertEquals(null, HabitCopy.words("me.near && enemy.x > 3 ? 'attack' :"))   // a part we cannot say: the code as it is
        assertEquals(null, HabitCopy.words("return 'idle';"))
    }
}
