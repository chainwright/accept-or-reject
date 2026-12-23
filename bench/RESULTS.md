# Break-it bench: results

224 cases that try to break the booth: hostile code from Junie, Junie that never answers, odd names, a day-long run, no network, and a monkey at the keyboard. The latest run of each class (every case of 22 December: [results.json](results.json)):

| Class | What it breaks | Cases | Pass | Log |
|---|---|---|---|---|
| A | Junie's output is hostile or broken: 28 payloads in one or both files and in the arena, plus 10 whole-file and pair cases | 94 | 94 | [22 Dec](run_2026-12-22.txt) |
| B | Junie slow or absent: a 3-second and the real 45-second cut, ignores SIGTERM, a helper holds stdout, net down, not installed, 3 MB of output, half a file | 10 | 10 | 22 Dec |
| C | Visitor input: empty, one letter, Cyrillic, Greek, emoji, spaces, digits, blocked words, the champion's name, a name 100 people already took | 25 | 25 | 22 Dec |
| D | 101 rounds back to back: a pair every round, cache stays at 40, history, temp folders, memory, journal | 20 | 20 | 22 Dec |
| E | QR and phone card: odd names, quotes, `&`, emoji, 300 characters, dense code; fits the QR, decodes, renders at 390 px | 42 | 42 | 22 Dec |
| F | Fight edge cases: double knockout, both stall, both shield, broken guard, the 20-second clock, exactly 0 hp | 20 | 20 | 22 Dec |
| G | No network all day: 25 rounds with Junie unreachable | 5 | 5 | 22 Dec |
| H | A monkey in the IDE for 10 minutes, booth mode: 12,975 random clicks, drags and keys | 8 | 8 | [19 Dec](run_2026-12-19.txt), [cases](monkey_result.json) |

Junie is never called here: `bench/stub/junie` comes first on the PATH and does what the case asks for. Runs with the real Junie are in [LIVE_PAIRS.md](LIVE_PAIRS.md).

Run it: `node bench/bench.js` (about 35 minutes, most of it class D), or `node bench/bench.js --only A,B,F`. Classes C, D and E also run the plugin's tests through Gradle, and E needs Playwright's Chromium. Class H is separate: `zsh bench/monkey.sh`, 10 minutes with a real IDE on the screen.

## What it did not catch

Two things got past these cases and were found by Junie reading the code on 22 December: three booth bugs, and a rounding error that refused pairs with 3 wins against 1. Both are fixed and have their own tests now. The story is in [AI_SHOWCASE.md](../AI_SHOWCASE.md).

The 19 December log ends with 23 failures. 21 came from the bench's own checker, which compared packed code with unpacked. One was a missing browser on that machine. One was a pair that took over a minute while two IDEs shared the computer. All of them are in the 22 December run again, and pass.

## What it found on 8 December, and the fixes

| what broke | fix | test |
|---|---|---|
| **Sandbox escape.** `me`, `enemy`, `module`, `__aorHit` and `Math` were host objects, so `me.constructor.constructor('return process')()` reached the real process. A one-line Junie change could write files, run commands, or `process.exit` the arena and the lane. Hangs outside the 25-ms budget came from a returned object with a looping `toString`, a thrown looping `message` getter, a Proxy, or a promise job. A syntax error crashed the arena and the lane. `Math` had no functions. | Everything the bot sees is built inside its context from a JSON string. The wrapper returns one primitive string. `microtaskMode: 'afterEvaluate'`. The host reads only an own data `message` of a native error. A syntax error idles with its reason. 267 cached fights give the same results. | 7 invariants in test_rules.js; A 31 cases; F Math |
| **Lane held past the cut.** `execFile` waited for Junie's stdout to close, so a Junie that ignores SIGTERM held the lane forever. Over 1 MB of output killed a run that had written a good pair. 5 temp dirs leaked per pair. A `bot_A.js` that is a directory crashed the lane. A dead lane left the old pair.json in place. | Spawn with no pipes, in its own group, and SIGKILL the group at the cut. Temp dirs are removed in a `finally`. `check()` rejects non-files and files over 1 MB. pair.json is removed at the start. | B 2 cases; A directory case; D temp-dir case |
| **Plugin.** `Engine.run` read to EOF before `waitFor`, so the 30/180-s timeouts never fired. `preparePair` re-used a stale pair.json. `unique()` threw on the 100th equal tag, so the tag screen hung. `Tags.clean` let spaces, Cyrillic and emoji through. Emoji in the card link came out as `??`. Dense code was cut inside a %-escape. An AUTO pair's card said "Junie wrote it". | Output is read on the side and the process tree is killed on timeout. pair.json is deleted first. `unique()` uses an open sequence. `clean()` keeps A–Z, at most 3. Encoding is per code point. The code is shortened by whole characters. The link carries `j=0` for AUTO and the card says "The arena wrote it". | BreakBenchRegressionTest (6 tests: 5 seen failing on the old code; the dense-code test was tightened afterwards, and its E twin fails on the old code); C 8; E 10 |
| **Dead end in a long run.** A fresh champion that no reserve change and no one-branch change beat, with Junie failing, got NONE: no fight, so it never tired, and the booth was empty from round 10 on. | Last resort before NONE: two different arena changes (AUTO, matters false). The defence tires the champion. | test_rules "still a pair"; D "every round got a pair" |
| **Same arena pair twice in a row** (2 in 101 rounds) while the champion kept defending. | `synth()` and the last resort skip the last offer. | test_rules "not the same arena pair again"; D "no pair shown twice" |

## Not covered

- Keys pressed within the same tick, and mashing during a fight: only inside the IDE, by the monkey.
- The card on a real phone. It's tested in Chromium at 390 px. It loads from https://automate-ai.live/aor/, so the phone needs internet. The booth itself plays offline (class G).
