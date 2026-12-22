This repo is Accept or Reject, a booth game that runs inside IntelliJ IDEA: a Kotlin plugin in plugin/, a fight engine and the pair maker in arena/ (plain Node), a static phone card in card/. README.md explains how it works.

Review the code for real defects that a visitor or the booth staff would hit during a long day at an event. Read plugin/src/main/kotlin/live/automateai/aor/Game.kt, BoothGit.kt, InitialsDialog.kt, Qr.kt, HabitCopy.kt, arena/lane.js, arena/arena.js and card/index.html in full before you answer.

Do not edit any file in the repo. You may write small throwaway scripts in /tmp/junie-review to prove a finding (node is available; do not start an IDE, do not call junie).

Write your answer to /tmp/junie-review/FINDINGS.md: at most 8 findings, most harmful first. For each: file and line; what a person at the booth would see; exact steps or input that trigger it; proof (a command and its output, or the code path quoted line by line); the smallest fix as a diff. Leave out style, naming, refactoring and anything you could not show happening. Fewer findings with proof are better than eight guesses.
