# Accept or Reject: review findings

I read Game.kt, BoothGit.kt, InitialsDialog.kt, Qr.kt, HabitCopy.kt, arena/lane.js, arena/arena.js and card/index.html in full. Only three findings are kept. They are ordered by harm. No repo file was edited. The throwaway scripts are in /tmp/junie-review (`tag.js`, `probe.js`).

I probed these and dropped them because I could not show a defect:
- QR pack/unpack and `enc` round trip: 32 of 32 real bot lines come back identical (`qr.js`).
- `plainWhy` on the 80 cached sentences: 0 changed.
- Sandbox escape through `this.constructor.constructor`: blocked.

The IDE was not started. Findings 1 and 3 are proven by the code path and a mirror script. Finding 2 is proven by running the card's own function.

---

## 1. A visitor who runs out the 12-s initials clock gets the tag "V", "V2", "V3", not "V<n>"

**Files and lines**
- `plugin/src/main/kotlin/live/automateai/aor/InitialsDialog.kt:53`, the timeout fallback.
- `InitialsDialog.kt:102`, `Tags.clean`.
- `Game.kt:751`, the call site.

**What the booth sees**
- The visitor walks away, or is slow, at the "TYPE YOUR INITIALS" screen.
- Their card, QR, ticker and header then show "V", or "V2", "V3" in later rounds. The tag has nothing to do with their visitor number.
- If the visitor won the title, the champion is named "V". That name goes into `champion_name`, `history.log`, the git author of the commit and the title plate "♛ V · champion".
- Three timeouts in a day give "V", "V2", "V3", which are indistinguishable from each other and from visitor numbers.

**Trigger**
1. Win or lose any fight.
2. Press nothing at the initials screen for 12 s.

**Proof (code path)**
```
InitialsDialog.kt:53  private fun finish() { ... if (initials.isEmpty()) initials = "V$visitor"; close(OK_EXIT_CODE) }
Game.kt:751           val tag = Tags.clean(dlg.initials, o.visitor)     // dlg.initials == "V3"
InitialsDialog.kt:102 val t = initials.uppercase().filter { it in 'A'..'Z' }.take(3)   // "V3" -> "V"
InitialsDialog.kt:103 return if (t.isEmpty() || t in BLOCKED) "V$visitor" else t         // t == "V": not empty, so no fallback
```
`Tags.clean` strips the digits, so the "V<n>" fallback produced by `finish()` never survives it.

Mirror of those lines (`node /tmp/junie-review/tag.js`):
```
visitor 3 times out -> initials="V3" -> tag="V"
visitor 7 times out -> initials="V7" -> tag="V2"
visitor 12 times out -> initials="V12" -> tag="V3"
```

**Smallest fix**
```diff
--- a/plugin/src/main/kotlin/live/automateai/aor/InitialsDialog.kt
+++ b/plugin/src/main/kotlin/live/automateai/aor/InitialsDialog.kt
@@ object Tags {
     fun clean(initials: String, visitor: Int): String {
+        if (initials == "V$visitor") return initials   // the dialog's own timeout fallback, digits included
         val t = initials.uppercase().filter { it in 'A'..'Z' }.take(3)
```

---

## 2. The take-home card says the champion "CAN HIT" when its cooldown is still running

**File and lines**
- `card/index.html:101` (`ready`), used at `:105` and `:107`.

**What the visitor sees on their phone**
- The ability text reads "CLOSE & KAI CAN HIT → DODGE" for `me.near && enemy.cooldown < 2 ? 'dodge' :`.
- On the big screen the same line is worded "almost ready to strike", or "ABOUT TO HIT" in lane.js `condOf`.
- The arena only lets a bot swing at cooldown 0. Attacking at cooldown 1 or 2 logs `attack-on-cooldown` and does nothing (`arena.js:145`).
- So the card tells the visitor that the line they picked fires when the champion can hit. It actually fires one or two ticks earlier. The card also contradicts the screen they just watched.

**Trigger**
- Any pick whose condition is `enemy.cooldown < 2`, `< 3` or `<= 2`.
- The built-in AUTO reserve has this line: `me.near && enemy.cooldown < 2` in lane.js `COND`.
- Likewise `dodgeCooldown` is treated as "CAN DODGE" at `< 3`.

**Proof**
`node /tmp/junie-review/probe.js` runs the card's own `ability()`:
```
me.near && enemy.cooldown < 2 ? 'dodge' : => CLOSE & KAI CAN HIT → DODGE
me.near && enemy.cooldown < 1 ? 'dodge' : => CLOSE & KAI CAN HIT → DODGE
me.near && enemy.cooldown <= 2 ? 'dodge' : => CLOSE & KAI CAN HIT → DODGE
```
`< 2` and `<= 2` are worded the same as `< 1`. `lane.js:319` already makes the right split: `n <= 1 ? CAN HIT : ABOUT TO HIT`, and `HabitCopy.words` does the same.

**Smallest fix** (a bound that matches arena.js: `cooldown < 1`, `<= 0` and `== 0` are ready)
```diff
--- a/card/index.html
+++ b/card/index.html
-    const ready = (op === '<' && x <= 3) || (op === '<=' && x <= 2) || ((op === '==' || op === '===') && x === 0);
+    const ready = (op === '<' && x <= 1) || (op === '<=' && x <= 0) || ((op === '==' || op === '===') && x === 0);
```
Lines that are close to ready then fall through to the `if (!s) return null` branch. The card shows the code itself, which is true.

---

## 3. When the arena process fails, the booth shows nothing, and the staff get no message

**Files and lines**
- `Game.kt:80`, the `status` label.
- `Game.kt:613`, the failure branch.
- `Game.kt:182`, the M-key message.
- `Game.kt:610`, the "Visitor N" status.

**What the booth sees**
- `Engine.fight` throws or times out, for example the 30-s limit, node missing or a bad champion file.
- The screen stays on the frozen choice with the picked hunk struck.
- `arena.choice` was already cleared and `idle` was stopped, so nothing says why. The IDE-mode "Next visitor" button is hidden (`Game.kt:176`).
- The only message, "The arena failed: …", goes into a label that is on no screen.

**Trigger**
1. Make `node arena.js` fail once. For example, rename `node`, or make the champion's `bot.js` unreadable.
2. Run a round and pick A or B.

**Proof (code path)**
```
Game.kt:80   private val status = JBLabel()...            // created
Game.kt:613  if (r == null) { fighting = false; status.text = "  The arena failed: ${err?.message}"; nextButton.isEnabled = true; return@ui }
```
Every placement in `start()` (`Game.kt:152-189`) adds `title`, `challTitle`, `grave`, `ticker`, `liveChip`, `junieNote`, `recent`, `nextButton`, `arena` and `editors`. `status` is added to none of them. A grep for `status` finds only assignments in Game.kt, plus unrelated words in the other files. So the text is never drawn.

- The same applies to the "(time ran out, picked at random)" text at `Game.kt:610` and to the M-key sound confirmation at `Game.kt:182`.
- Also in that branch, `round++` (`Game.kt:604`) already ran and no history line was written, so the visitor numbering skips.
- Not run: no IDE was started.

**Smallest fix**
```diff
--- a/plugin/src/main/kotlin/live/automateai/aor/Game.kt
+++ b/plugin/src/main/kotlin/live/automateai/aor/Game.kt
-                if (r == null) { fighting = false; status.text = "  The arena failed: ${err?.message}"; nextButton.isEnabled = true; return@ui }
+                if (r == null) { fighting = false; status.text = "  The arena failed: ${err?.message}"; junieNote.text = status.text.trim()
+                    arena.setBanner("TRY AGAIN", "the arena had a hiccup · press A or B", Booth.MUTED, keys = true)
+                    thisLogger().warn("AOR fight failed", err); nextButton.isEnabled = true; return@ui }
```
This makes the message visible through the ticker label and the arena banner, and puts the exception in idea.log.
