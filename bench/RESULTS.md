# Break-it bench: results

## 19.12.2026 re-run (build c13f839, review r10b: "about 220 cases" was the 08.12 build)
204 cases. Full run ([run_2026-12-19.txt](run_2026-12-19.txt), 43 min): 181 pass. The 22 class-E failures were the bench's own
checker, not the booth: since 19.12 the card link packs the code (`~A` = `" ? 'attack' :"`, Qr.kt PACK) and cuts the sentence with
"...", and the checker compared the raw text; fixed in 545afb5, class E re-run 22/22 (the card page itself always unpacked, as the live
cards show). One class-G case ("each pair ready in < 60 s") was slow while two IDE runs shared the machine; G alone 5/5
([run_2026-12-19_G.txt](run_2026-12-19_G.txt)). Classes A, B, C, D, F, H all pass.

## 08.12.2026 (rule 19440/19442)

Run: `node bench/bench.js` (one command; about 25 min, mostly the 101-round class D run). It makes 212 generated cases. Each case
gets its own temp home under the scratch folder, with its own TMPDIR, a copy of the reserve cache and its own champion file.
Junie is never called: `bench/stub/junie` comes first on PATH and does what the case asks for (hostile files, sleeping, ignoring
SIGTERM, leaving a helper process behind, no network, not installed, garbage output). The Kotlin half (C, D journal, E encoding)
runs through `./gradlew test -PaorBenchOut=…` (`BenchHarnessTest`). Card rendering (E) uses headless Chromium (Playwright) at
390 px. Class H is separate: `zsh bench/monkey.sh` (one IDE, 10 min). Per-case results are in `bench/results.json`.

"Fixed" = the same case failed on the code before the fixes and passes now. The node classes were re-run on `git archive 8d0f242`.
The Kotlin classes were re-run with the old `Engine/InitialsDialog/Game/Qr/Outcome.kt` and the old `card/index.html` checked out.

| class | what it breaks | cases | pass | fail | fixed |
|---|---|---|---|---|---|
| A | Junie's output is hostile or broken (28 payloads × lane A-only / lane both / arena fight, plus 10 whole-file and pair cases) | 94 | 94 | 0 | 31 |
| B | Junie slow or absent: 3-s and real 45-s cut, ignores SIGTERM, helper holds stdout, net down, not installed, 3 MB of stdout, half a file | 10 | 10 | 0 | 2 |
| C | visitor input: initials (empty, 1 letter, Cyrillic, Greek, emoji, spaces, digits, blocklist), same as champion or as 5/100 earlier players, one name on every surface | 25 | 25 | 0 | 8 |
| D | 101 rounds back to back (stub Junie, plugin loop): pair every round, cache keeps 40, lane.log, history growth, temp dirs, memory, journal replay, DEFENDS ×N agreement | 16 | 16 | 0 | 3 (see below) |
| E | QR/card: won/lost/standoff × odd tags × quotes, &, emoji, 300 chars × dense code; ≤ 190 bytes, version ≤ 8, decodes; renders at 390 px with no %-escapes or "undefined" | 42 | 42 | 0 | 10 |
| F | fight edge cases: double KO, both stall, both shield, GUARD BREAK, 20-s clock, hp exactly 0, standoff, no reign, forfeits, determinism | 20 | 20 | 0 | 1 |
| G | offline all day: 25 rounds with Junie unreachable | 5 | 5 | 0 | 0 |
| H | IDE monkey, 10 min in the booth frame (`-Daor.frame=ide`, kiosk, stub Junie): 12,922 random clicks, wheels, drags and key chords | 8 | 7 | 1 | – |
| **all** | | **220** | **219** | **1** | **52 (+3 in D)** |

D has no baseline run (its driver came after the first fixes). Its three defects were seen failing in the bench's own runs:
the dead end (NONE every round from round 10) and the repeated AUTO pair (2 in 101 rounds). The temp-dir leak was measured by
the probe before the fix: 5 dirs per prepared pair. All three now have tests in `arena/test_rules.js`, or a D case.

## Fixes (each with a test that failed before and passes after)

| commit | what broke | fix | test |
|---|---|---|---|
| 34b354f | **Sandbox escape.** `me`, `enemy`, `module`, `__aorHit` and `Math` were host objects, so `me.constructor.constructor('return process')()` reached the real process. A one-line Junie change could write files, run commands, or `process.exit` the arena and the lane. Hangs outside the 25-ms budget came from a returned object with a looping `toString`, a thrown looping `message` getter, a Proxy, or a promise job. A syntax error crashed the arena and the lane. `Math` had no functions. | Everything the bot sees is built inside its context from a JSON string. The wrapper returns one primitive string. `microtaskMode: 'afterEvaluate'`. The host reads only an own data `message` of a native error. A syntax error idles with its reason. 267 cached fights give the same results. | 7 invariants in test_rules.js; A 31 cases; F Math |
| 23b8440 | **Lane held past the cut.** `execFile` waited for Junie's stdout to close, so a Junie that ignores SIGTERM held the lane forever. Over 1 MB of output killed a run that had written a good pair. 5 temp dirs leaked per pair. A `bot_A.js` that is a directory crashed the lane. A dead lane left the old pair.json in place. | Spawn with no pipes, in its own group, and SIGKILL the group at the cut. Temp dirs are removed in a `finally`. `check()` rejects non-files and files over 1 MB. pair.json is removed at the start. | B 2 cases; A directory case; D temp-dir case |
| 23b4e1f | **Plugin.** `Engine.run` read to EOF before `waitFor`, so the 30/180-s timeouts never fired. `preparePair` re-used a stale pair.json. `unique()` threw on the 100th equal tag, so the tag screen hung. `Tags.clean` let spaces, Cyrillic and emoji through. Emoji in the card link came out as `??`. Dense code was cut inside a %-escape. An AUTO pair's card said "Junie wrote it". | Output is read on the side and the process tree is killed on timeout. pair.json is deleted first. `unique()` uses an open sequence. `clean()` keeps A–Z, at most 3. Encoding is per code point. The code is shortened by whole characters. The link carries `j=0` for AUTO and the card says "The arena wrote it". | BreakBenchRegressionTest (6 tests: 5 seen failing on the old code; the dense-code test was tightened afterwards, and its E twin fails on the old code); C 8; E 10 |
| ecfe1fe | **Dead end in a long run.** A fresh champion that no reserve change and no one-branch change beat, with Junie failing, got NONE: no fight, so it never tired, and the booth was empty from round 10 on. | Last resort before NONE: two different arena changes (AUTO, matters false). The defence tires the champion. | test_rules "still a pair"; D "every round got a pair" |
| 9451390 | **Same arena pair twice in a row** (2 in 101 rounds) while the champion kept defending. | `synth()` and the last resort skip the last offer. | test_rules "not the same arena pair again"; D "no pair shown twice" |

## Open failures

- **H: the input lock lets two IDE windows through.** In 10 min, 12,922 events: the arena tab stayed open, 21 rounds were
  played, the IDE stayed full screen, and the log has no plugin ERROR. But two floating tool windows opened:
  - "Version Control" at 9.5 s, after a click on the tool-window stripe button (`SquareStripeButton` at the bottom-left
    edge, 0,1032).
  - "Notifications" at 8 min 25 s, while the tag screen was up.
  Cause: the lock (Kiosk.kt, IdeEventQueue dispatcher) does not cover stripe-button clicks, or the notification balloon
  opening into a floating window. Not fixed: proving a fix needs another IDE run, and one run is the limit. Next step:
  hide the stripe buttons in the booth frame and call `ToolWindowManager.hideToolWindow` on any tool window that becomes
  visible. Details are in `bench/monkey_result.json`; the run log is in the scratch folder `c9bench/monkey-1796775415/runide.log`.

## Not tested, and why

- The press state machine in Game.kt (A and B within one tick, mashing during the fight and the result, the time-out pick, idle).
  It only runs inside the IDE: Game needs a Project, editors and Swing timers. Read by hand: `decide()` clears `choosing` first,
  so a second key is ignored, and keys are ignored while `fighting`/`crowning`. The H monkey posts A/B/Space among its events.
- InitialsDialog key handling (a non-Latin keyboard layout): IDE only. `Tags.clean` now filters to A–Z anyway.
- The card on a real phone: it loads from https://automate-ai.live/aor/, so **the phone needs internet**. The booth itself plays
  offline (G). Only Chromium at 390 px was tested; iOS Safari and a phone camera on the TV were not.
- JVM heap over 100 rounds: there was no IDE in D. The node side was measured (lane maxRSS flat, 600 in-process fights flat after GC).
- The real Junie (no token, by rule): stub only.
