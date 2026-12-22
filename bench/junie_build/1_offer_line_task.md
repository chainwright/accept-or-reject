This repo is Accept or Reject, a booth game that runs inside IntelliJ IDEA (Kotlin plugin in plugin/, fight engine in arena/).

Problem. Before a visitor picks A or B, the offer shows one short line about the 5 test fights the pair went through (HabitCopy.stake in plugin/src/main/kotlin/live/automateai/aor/HabitCopy.kt, used in Game.kt). When the pair does not decide the fight (matters = false) the line must not hide that. Today it is honest only when the champion beat both sides or both sides beat the champion. In every other case with matters = false (for example 2 wins of 5 for A and 2 of 5 for B) it falls back to "both tried 5× on NAME", the same text a deciding pair gets, so the visitor cannot tell the choice will not matter much.

What we need.
1. With matters = false and both win rates known, the visitor always reads that the two sides did about the same in the tests. Keep the two existing honest texts for the two clear cases.
2. A pair with matters = true must keep "both tried 5× on NAME": it must never hint which side won.
3. Unknown win rates (null) keep the current text.
4. Plain words a person who does not code understands from 3 metres away, no longer than the longest existing variant, because the line has to fit. Check how the line is built in Game.kt and which test guards the fit.
5. Add or update unit tests in HabitCopyTest.kt for every branch, including win rates at the thresholds.

Run the plugin tests from plugin/ with ./gradlew test --tests '*HabitCopyTest*' and then every other test class that measures this line. Do not change anything else, do not commit. At the end, list the files you changed and what you were unsure about.
