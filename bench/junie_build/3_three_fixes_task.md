This repo is Accept or Reject, a booth game that runs inside IntelliJ IDEA (Kotlin plugin in plugin/, pair maker and fight engine in arena/, static phone card in card/index.html).

You reviewed this code earlier and reported three defects. The report is in ../FINDINGS.md. We checked all three against the code and they are real. Fix them, with these decisions from our side:

1. Initials timeout (InitialsDialog.kt, Tags.clean). Accepted as you proposed. Add tests: visitors 3, 7 and 12 who time out get V3, V7 and V12; typed letters and the blocked list behave as before; two different visitors never end up with the same tag after Tags.unique.

2. Phone card (card/index.html, ability()). The defect is accepted, your fix is not: falling back to raw code is worse for a fan. Use the words the booth uses for the same line, see condOf in arena/lane.js: a cooldown bound of 1 or less is "CAN HIT", a higher low bound is "{R} IS ABOUT TO HIT" / "YOU'RE ABOUT TO HIT". Leave the dodgeCooldown wording as the booth has it in condOf. Show with a small node check over the lines in arena/cache/*_A.js and *_B.js that the card and condOf now say the same for every cooldown term.

3. Arena failure (Game.kt, the r == null branch). Accepted: the visitor must see that the fight did not happen and which keys to press, and the exception goes to idea.log. Make sure the failed round leaves the screen in a state where A, B or Space starts the next round, and that the visitor number does not skip. Check what else in Game.kt writes to the status label that is on no screen; if nobody can see it, remove the label and say so, but keep the sound on/off confirmation visible somewhere for staff.

Keep each fix as small as you can. Run from plugin/ (the shell already starts in the repo root): ./gradlew test, and the node tests arena/test_rules.js and arena/habit_test.js. Do not start an IDE, do not call junie, do not commit. At the end list the files you changed, what you tested, and what you could not test.
