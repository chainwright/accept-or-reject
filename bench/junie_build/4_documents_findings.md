# Findings: README.md, JUDGES.md, AI_SHOWCASE.md against code and logs

No repo file was edited. Checked by reading the code and logs, and by running `node arena/offline_test.js`, `node arena/card_cond_check.js` and a one-line float check.

## Findings (most misleading first)

### 1. "Every pair ... the two changes do different things" is not true of the last-resort pairs
- Statement: README.md:55: "Every pair, live or not, is checked before a visitor sees it: each side changes exactly one line, the two changes do different things, and whether the pick decides the fight in at least 2 of 5 test fights."
- Code:
  - `arena/lane.js:628-636` (`synthAny`): "Last of all two lines with the same action but different conditions ... Still a real choice of timing." The loop entries `[notLast, false, lively]` and `[notLast, false, by]` set `same = !diff`.
  - `lane.js:538-539` returns that pair as `AUTO`, `matters:false`, `same:true`. Nothing checks it with `checkPair`, which is where "same action" is rejected (`lane.js:411`).
  - `lane.js:520-534`: a LIVE pair that does not decide the fight (`usable`) is also shown, as the very last choice.
- Replacement: "Pairs are checked for one changed line each, different actions and a pick that decides 2 of 5 fights; if nothing passes, a weaker pair is shown."

### 2. The "2 of 5" threshold is a float comparison and rejects one 2-fight split
- Statements:
  - README.md:55 "decides the fight in at least 2 of 5 test fights".
  - AI_SHOWCASE.md:25 "it decides the fight in at least 2 of 5 test fights".
- Code: `lane.js:31` `MATTERS = 0.4`. `lane.js:419` `matters = Math.abs(wa - wb) >= MATTERS`, with `wa`, `wb` = wins/5 (`lane.js:400`).
- Proof: `node -e "console.log(0.6-0.2)"` prints `0.39999999999999997`. A pair that wins 3/5 against 1/5 (a 2-fight gap) fails the check, and is logged as "choice does not matter (0.6 vs 0.2)". Gaps 0/2, 2/4 and 3/5 pass (0.4 exactly).
- The rule is a gap in wins between the sides, not "the pick decides the fight".
- Replacement: "the two sides' wins in 5 test fights differ by at least 2 (a 3-vs-1 split is wrongly refused)."

### 3. "Before each pair the lane checks for a network" is true only with a token and no proxy variable
- Statement: README.md:46: "before each pair the lane checks for a network, and without one it goes straight to the reserve instead of waiting for Junie's 45-second limit".
- Code:
  - `lane.js:463`: `const offline = !!process.env.JUNIE_TOKEN && !(await hasNetwork());`
  - `lane.js:117`: `hasNetwork` returns true at once if `HTTPS_PROXY`, `https_proxy`, `ALL_PROXY` or `all_proxy` is set. The comment at `lane.js:112` says "with one set nothing is skipped".
- So behind a proxy with Wi-Fi down, the booth waits the full 45 s.
- Replacement: "With a token set and no proxy variable, the lane checks for a network first and, without one, goes straight to the reserve."

### 4. "which every live run adds to": only passing live pairs are saved, and only the newest 40 are kept
- Statement: README.md:43: "the reserve in `arena/cache`, which every live run adds to".
- Code:
  - `lane.js:507-510`: `toCache` is called only when `c.ok` and the pair is not a repeat or flat one.
  - A LIVE pair shown via `usable` or `rerun` (`lane.js:526-533`) is never cached.
  - `lane.js:675` `keep = 40`: older pairs are deleted on the next write. `arena/cache` holds 44 pairs now, so the cap is applied lazily.
- Replacement: "which every live pair that passes the checks is added to (newest 40 kept)".

### 5. "the losing change ... never by waiting" is a request to Junie, not something the arena enforces
- Statement: AI_SHOWCASE.md:36: "both bots keep trading blows, and the losing change loses by attacking at a bad moment, never by waiting".
- Code: that rule is only prompt text (`lane.js:35`).
  - `lane.js:415-418`: "a passive side may be the losing one (it ends in a 5-s standoff); both passive is no fight at all. Requiring both sides to trade blows made Junie miss 3 of 3".
  - The only pass/fail test is `dull`, which needs both sides to end in a standoff.
  - The model log shows passive winners/losers are accepted: `bench/models_2026-12-07.txt` default #3 "Shield when near if attack is not ready yet." and gemini "Dodge ..." pairs.
- Replacement: "we ask Junie for two bots that keep trading blows; the arena only refuses a pair where both end in a standoff."

### 6. "last run on 19 December" and "all pass" hide that the saved full run had 23 failures, and the fix has no log
- Statements:
  - README.md:76: "the break-it bench, 204 hostile and long-run cases, last run on 19 December ... results and what failed in `bench/RESULTS.md`".
  - bench/RESULTS.md:8: "Classes A, B, C, D, F, H all pass".
  - bench/RESULTS.md:4-6: the 22 class-E failures "were the bench's own checker ... class E re-run 22/22".
- Log: `bench/run_2026-12-19.txt` ends "204 cases, 181 pass, 23 fail".
  - Of the 22 E lines, 21 are "code decodes as '~...'".
  - The 22nd is "FAIL E card page render ran -- ... playwright install": Playwright was not installed, so the card render was never tested. It is not a checker bug.
  - There is no saved log of the E re-run (only `run_2026-12-19_G.txt` for G).
- Also stale: bench/RESULTS.md:48-58 still lists H "Not fixed" and "two IDE windows through". But `Kiosk.kt:98-118` now hides the stripes and status bar and hides any tool window that shows. `run_2026-12-19.txt` has 8 of 8 "pass H".
- Replacement (README): "204 cases; the saved full run of 19 December passed 181, the rest were a checker bug and a missing Playwright."

### 7. If no one lands a hit, sudden death does not "go on": it ends the fight, and the champion keeps the title
- Statement: README.md:59: "If nobody lands a hit in the first five seconds, sudden death starts: shields, dodges and retreats stop working, and each bot falls through to its own next line."
- Code: `arena.js:169-173`.
  - At tick 50 with no blow, sudden death starts (`sd = true`).
  - At tick 80 (`standoffAt + 30`) with still no blow, `reason='standoff'; winner='champion'`.
- The switch-off only rewrites single-line branches of the form `cond ? 'dodge'|'shield'|'retreat' :` (`arena.js:26-31`). A defensive action written any other way keeps working.
- Replacement: "...sudden death starts; if still nobody hits after 3 more seconds, the fight ends and the champion keeps the title."

### 8. "Every number links to the file it comes from", but "0 live pairs out of 3" has no log
- Statement: AI_SHOWCASE.md:5 "Every number links to the file it comes from." AI_SHOWCASE.md:36: "A hard rule that both changes must attack gave 0 live pairs out of 3".
- Evidence: no file in `bench/` holds those 3 runs. The only trace is a code comment (`lane.js:416` "made Junie miss 3 of 3 (08.12)").
- Replacement: "A hard rule that both changes must attack gave no live pair in 3 tries (not logged)."

### 9. Commit and build ids cited as proof do not exist in this repository
- Statements:
  - JUDGES.md:40 "ZOE's is `c87b35e`" (also `card/play/index.html:226`).
  - AI_SHOWCASE.md:63 "build 7388deb" and :64 "build 9d5546c".
  - bench/RESULTS.md:3 "build c13f839", :5 "545afb5", :19 "8d0f242".
- Evidence: `git cat-file -t <id>` fails for all six ("Not a valid object name"). The repo has 185 commits, and the lane logs carry no build id.
- Replacement: "ZOE's is c87b35e in the filmed booth's own repo (not in this one)", or drop the ids.

## Statements checked and found true
- Arena/README "How a fight works":
  - README.md:59: 10 ticks a second, 20 s at most (`arena.js:12`, 200 ticks).
  - README.md:59: the five actions (`arena.js:19`).
  - README.md:59: the tired champion loses 8 hp per defence, up to 6 (`arena.js:97-98`; `Engine.kt:115` mirrors it).
  - README.md:59: sudden death starts after 5 s without a blow (`standoffAt: 50`).
- Arena/README "What's in the repo": README.md:72 one fresh `vm` context per call per bot, 25 ms budget (`arena.js:18,79-82`); forfeit on a timeout (`arena.js:175`).
- Pair checks:
  - README.md:55 / AI_SHOWCASE.md:26: a side that stands still, or whose line fires fewer than 3 times, is ranked below livelier pairs (`FIRE_MIN = 3`, `flatWhy`).
  - README.md:55: if the champion beat both sides the screen says so (`HabitCopy.stake`, `winA<0.2 && winB<0.2`).
- Live pairs and logs:
  - README.md:53 / JUDGES.md:47 / AI_SHOWCASE.md:58-64: 18 of 27 live in the three runs (7 + 6 + 5), all remaining pairs CACHED.
  - Per-run live ranges: 17-45 s, 15-41 s (14.8-40.5), 14-23 s (14.2-22.6).
  - Per-run reasons for non-live pairs: run 1 (2 × 45 s, files missing / no matter), run 2 (45-s limit once, repeats once, "does not matter"/same action once), run 3 (3 × 45 s, once "barely fires").
  - AI_SHOWCASE.md:38 / JUDGES.md:49 / LIVE_PAIRS.md: effort log 0 of 4 vs 3 of 4, those three in 17.8-20.2 s, 2 live.
  - AI_SHOWCASE.md:38 / `lane.js:92`: quiet gap of at most 13.9 s in 93 sessions, 90 % under 7.3 s; restart after 16 s (`STALL_MS`) with at least 17 s left.
  - AI_SHOWCASE.md:17: runs are cut at 45 s (`JUNIE_TIMEOUT_MS`); the first passing pair stops the other run (`stopRuns`).
  - JUDGES.md:36 / AI_SHOWCASE.md:11: two Junie runs per visitor (`parallel` = 2; the plugin passes `--tries 1`, `Engine.kt:69`).
  - AI_SHOWCASE.md:17: the pair is prepared while the current fight plays (`Game.kt:630`).
- AI_SHOWCASE.md:44-52 (model table):
  - Usable counts and times for all five setups match `bench/models_2026-12-07.txt`.
  - gemini-3.8-flash/low is the code default (`lane.js:138`).
- AI_SHOWCASE.md:54:
  - Guidelines test: 20.8-25.9 s vs 12.5-22.0 s, one of three not usable (`bench/guidelines_2026-12-09.txt`).
  - The repo has no `.junie` folder.
- Labels and screen text:
  - README.md:40-44 / AI_SHOWCASE.md:68-72: the LIVE/CACHED/AUTO labels and their sub-lines (`Game.kt:495-499`).
  - AI_SHOWCASE.md:90: "both did about the same in tests" (`HabitCopy.kt:30`).
  - AI_SHOWCASE.md:98: "THE FIGHT DID NOT HAPPEN" (`Game.kt:615`).
- AI_SHOWCASE.md:98 `node arena/card_cond_check.js` prints "131 terms checked (11 from the cache), 0 differ".
- JUDGES.md:30: `node arena/offline_test.js` passes, "reserve pair in 6.8 s" (7.2 s wall).
- JUDGES.md:50: playtest with 14 people; 10 + 2 + 1 + 1 and 3 of 5 then 7 of 9 add up.
- Keys and kiosk:
  - README.md:30,34 / JUDGES.md:22: Space, A, B and M; staff chord Ctrl+Alt+Shift+Q; `-PaorKiosk`, `-PaorAutoplay`, `-PaorHome`, `-PaorProject` exist in `plugin/build.gradle.kts:35-53`.
  - JUDGES.md:22: the choice clock is 10 s (100 ticks of 100 ms, `Game.kt:511`).
  - JUDGES.md:24: initials are three letters (`take(3)`, `InitialsDialog.kt:102`).
- Git and the champion's code:
  - README.md:67 / JUDGES.md:25: the booth folder becomes a git repo only if it has no `.git`, and each title is a commit with the fan's tag as `--author` (`BoothGit.kt:31-52`); the first call also commits the starter as KAI.
  - README.md:67: Annotate is switched on after a title (`BoothAnnotate`; it silently skips after 4 failed tries).
  - README.md:63-65: "N lines picked by M fans" (`Lineage.credit`), the OUT label with time held (`Eviction.outLabel`), "NOW ABOVE" for inserts (`Eviction.overLabel`), and the banner at 2x (`BANNER_SCALE`).
  - README.md:61: dead copies of an existing condition are removed on a new title (`DeadBranches.prune`).
- AI_SHOWCASE.md:78: the "bot_B.js: <line>" strip is the file as written (`lane.js:162-164`).
- AI_SHOWCASE.md:82 / README.md:20: IntelliJ IDEA 2026.2.5 (`build.gradle.kts:15`).
- README.md:76 / JUDGES.md:48: 204 cases. The 19 December log has 204 (94+10+25+20+22+20+5+8).
- README.md:3 / AI_SHOWCASE.md:88-96: the 22 December session files are in `bench/junie_build`, and the git history has the matching "Three booth bugs found and fixed by Junie" commit.

## Not verified
- JDK 21 and Node 20 minimums: no toolchain line found in the Gradle files.
- "Cmd+Q quits as usual" (README.md:30): not tested. In kiosk mode `Kiosk.kt:194-201` swallows every key except the game's and the staff chord.
- The video, the browser-play URL, and the phone behaviour: no IDE or network was used.
