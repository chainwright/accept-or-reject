# We played Accept or Reject on our own code

![Two of Junie's changes to our plugin, one accepted and one rejected](media/junie_accept_reject.png)

Accept or Reject is a booth game inside IntelliJ IDEA. Junie writes two one-line changes to a robot's code, and a visitor accepts one before the next fight proves whether it was the right call.

On 22 December we did the same with the game's own code. Junie proposed, we accepted or rejected. Here are all seven rounds. The tasks, answers and diffs are in [bench/junie_build](bench/junie_build), as they were.

## Round 1. A screen that hid something

**Task.** Before a visitor picks, the screen says how the two changes did in five test fights. When the pick wouldn't decide the fight, it still said "both tried 5× on KAI", the same words a deciding pair gets.

**Junie's change.**

```diff
-            else -> "both tried 5× on $name"
+            else -> "both did about the same in tests"
```

**ACCEPTED.** One line, with tests for every branch. We cut three of the test lines: one was a repeat, two covered a case that can't happen. ([task](bench/junie_build/1_offer_line_task.md), [diff](bench/junie_build/1_offer_line_junie.diff))

## Round 2. "Review it, at most eight findings, proof required"

Junie read eight files and came back with three findings, plus a list of what it had checked and dropped. All three were real. Our own bench of 204 cases had missed them. ([task](bench/junie_build/2_review_task.md), [findings](bench/junie_build/2_review_findings.md))

They became the next three rounds.

## Round 3. The visitor called V2

**The bug.** Let the clock run out on the initials screen and you were named V, V2 or V3 in order of appearance. Visitor 7 could go into the git log as V2.

**ACCEPTED as proposed**, with tests we asked for: visitors 3, 7 and 12 now get V3, V7 and V12.

## Round 4. The card that spoke too early

**The bug.** The phone card said KAI CAN HIT for a line that fires a moment earlier. The booth screen had it right: ABOUT TO HIT.

**Junie's change.** Tighten the check, and let every other line fall back to the code itself.

**REJECTED.** A fan shouldn't have to read `enemy.cooldown < 2` on their phone. We asked for the booth's own words, plus a check that the two places agree.

**Second try, ACCEPTED.** [131 terms compared, 0 differ](arena/card_cond_check.js).

## Round 5. The booth that froze

**The bug.** If the arena process crashed, the only message went to a label that was on no screen.

**ACCEPTED, with a request.** The visitor number must not skip, and any booth key must start the next round. Junie said plainly that it hadn't run this screen, so we did: in the IDE, with an arena that dies on the second fight. The visitor sees THE FIGHT DID NOT HAPPEN, and the next key starts a new round under the same number. That run also showed a line of text touching the keycaps, and the longer card text from round 4 pushing Junie's sentence off the card. We fixed both by hand. ([task](bench/junie_build/3_three_fixes_task.md), [answer](bench/junie_build/3_three_fixes_answer.md), [diff](bench/junie_build/3_three_fixes_junie.diff))

## Round 6. "Check every sentence we wrote against the code"

**Task.** Read our three documents, take every statement that can be true or false, and open the code or the log behind it. Junie came back with nine findings and a list of what held up. ([task](bench/junie_build/4_documents_task.md), [findings](bench/junie_build/4_documents_findings.md))

The best one looked like a wording problem. We wrote that a pick matters when one change wins at least 2 more test fights out of 5. Junie ran the numbers:

```
$ node -e "console.log(0.6 - 0.2)"
0.39999999999999997
```

The arena compared that with 0.4. So a pair with 3 wins against 1 was thrown away as "choice does not matter", and nobody had noticed.

**REJECTED, the fix.** Junie suggested correcting the sentence to say that 3 against 1 is refused.
**ACCEPTED, the finding.** The sentence was right and the code was wrong. We fixed [the comparison](arena/lane.js) and added a test for all 36 results. The other findings went into the text you're reading.

## Round 7. The page we'd only just finished

**Task.** Break [the browser version](https://automate-ai.live/aor/play/) of one round, on a phone, with fast fingers and a slow network. ([task](bench/junie_build/5_browser_page_task.md), [findings](bench/junie_build/5_browser_page_findings.md))

Four findings, **all ACCEPTED**. Type ßßß as your three letters and you got six, SSSSSS. Turn the phone after the knockout and the fighters stood in the wrong place. If the fight file didn't load, you were left on "Hands off" for good. And our own check of the fights broke if one environment variable was set.

## What we'd tell another team

- Ask for proof and cap the number of findings. In three reviews we got sixteen, and each came with something we could run or open.
- Give the decision, not only the bug. "Accepted, but your fix is not" with the reason got us the right fix on the second try.
- Read the "not tested" list first. It told us exactly which screen to run ourselves.

The rounds ran in Junie CLI on Claude Sonnet, through its own-key option. The first two weeks of the plugin and the arena were written without Junie; this page is its part in our own code.

---

# Junie inside the game

Junie also plays, live, at the booth. It writes the two changes for whatever bot holds the title right now. When it misses, the booth uses a pair Junie wrote earlier. The numbers link to their logs.

![A pair Junie wrote a few seconds earlier, offered as A and B](media/junie_pair_offer.png)

## Where Junie sits

The arena (`arena/lane.js`) starts two `junie --task …` runs side by side, each in a temp folder that holds the champion's `bot.js`. The task gives Junie three things:

- how the last fight went,
- a scouting report on the champion,
- the rule: create `bot_A.js` and `bot_B.js`, each one line different from the champion.

The first run whose pair passes the checks below is taken, and the other run is stopped. Runs are cut at 45 seconds. The pair is prepared while the current fight and its result screen play, so its preparation starts as soon as the fight does.

## Every pair is tested before a visitor sees it

A pair from Junie isn't shown just because it exists. The arena checks it first:

- each side changes exactly one line;
- the two sides do different things;
- the pick should matter: over 5 test fights, one side has to win at least 2 more than the other. A pair where it doesn't is a last resort, and if the champion beat both sides in the tests, the screen says so;
- a side that just stands still, or whose new line fires fewer than 3 times, ranks below every livelier pair.

It's the loop a developer has with a test suite. Junie writes the code, the arena runs it and decides whether it's good enough to show.

Between visitors the right pane of the IDE shows Junie's session as it happens: the two runs, the moment each file is written, the five test fights, and the two changed lines (without saying which one is A, so the pane never gives the winner away).

![Junie's session for the next pair, folded once the pair is ready](media/junie_session_pane.png)

## What Junie got wrong, and what we changed

**Safe moves.** Early on Junie kept offering shield, dodge and retreat. All three are safe, and the fights turned into two bots staring at each other. Nobody at a booth wants to watch that. A hard rule that both changes must attack gave 0 live pairs out of 3, so we softened it: we ask Junie for two bots that keep trading blows and a losing change that loses by attacking at a bad moment, and the arena refuses a pair where both end in a standoff. The arena also has sudden death: if nobody lands a hit in the first five seconds, defence stops working (`arena/arena.js`).

**Runs that went quiet.** On 19 December most runs sat on one model request until the 45-second limit. Passing low reasoning effort as an environment variable as well as the flag fixed it: 0 of 4 preparations finished inside 45 seconds with the flag alone, 3 of 4 with both, those three in 18 to 20 seconds ([bench/effort_2026-12-19.txt](bench/effort_2026-12-19.txt)). A run that stays quiet for 16 seconds with its pair unwritten is now started again once; runs that did write a pair never went quiet for longer than 13.9 seconds in 93 sessions ([bench/junie_quiet.py](bench/junie_quiet.py), [output](bench/junie_quiet_2026-12-19.txt)).

## Picking the model

We ran the same task on five setups, three runs each ([bench/models_2026-12-07.txt](bench/models_2026-12-07.txt)). "Usable" means the pair passed the checks above.

| Model / effort | Usable pairs | Time |
|---|---|---|
| gemini-3.8-flash / low | 3 of 3 | 13.3–17.7 s |
| gpt-6.1-terra / none | 3 of 3 | 23.1–25.1 s |
| Junie default | 2 of 3 (one run wrote no file in 60 s) | 14.6–20.4 s (the two usable runs) |
| claude-haiku-5-5 / low | 1 of 3 (twice the pick didn't matter) | 28.8–32.4 s |
| gemini-3.5-flash-lite / minimal | 0 of 3 (changed two lines, or the pick didn't matter) | 9.0–15.7 s |

Of the setups that never failed a check, gemini-3.8-flash was the fastest, so it's the default, at low effort. The session in our video ran on Claude Sonnet.

We also tried the tidier setup: the fixed rules in `.junie/guidelines.md`, which Junie loads with `--trust-project`, and only the fight and the scouting report in the task. Junie followed the file fine. It was just slower, 20.8–25.9 s against 12.5–22.0 s, and one pair of three didn't pass ([bench/guidelines_2026-12-09.txt](bench/guidelines_2026-12-09.txt)). So the rules stay in the one task, and the repo has no `.junie` folder.

## How often the pair is really live

Three IDE runs on 19 December, nine pairs each, every pair logged:

| Run | Live pairs | Live pair ready in | Why the others weren't live |
|---|---|---|---|
| [first](bench/lane_fix_run8_2026-12-19.txt) | 7 of 9 | 17–45 s | twice no usable live pair inside 45 s |
| [second](bench/lane_r10b_2026-12-19.txt) | 6 of 9 | 15–41 s | the 45-s limit once; both runs repeated the last pair once; picks that changed nothing once |
| [third](bench/lane_r10c_2026-12-19.txt) | 5 of 9 | 14–23 s | no usable live pair inside 45 s three times; a line that barely fired once |

When there is no live pair, the booth uses a pair Junie wrote in an earlier live run and tests it again on the current champion. Every pair says where it came from:

| Label | Meaning |
|---|---|
| LIVE | Junie wrote it just now for this champion |
| CACHED | Junie wrote it in an earlier live run; the arena moved it onto this champion and tested it again |
| AUTO | the arena tried small one-line changes itself |

If the booth Wi-Fi drops, or there's no Junie token, the game keeps going on CACHED and AUTO pairs, and the label says so.

## Showing Junie at work without faking it

We wanted the TV to show Junie typing. Junie's CLI with `--output-format json-stream` reports finished steps ("Edited files: Created bot_A.js"), not tokens. So the booth shows Junie's real steps instead of a typing animation. The strip at the bottom shows the line Junie just wrote, `bot_B.js: <the new line>`, the moment each file exists.

## IntelliJ IDEA is the stage

The game is an IntelliJ IDEA plugin (2026.2.5), not a web page made to look like an IDE. The two versions sit in real editors. Every new title is a real git commit of `bot.js` authored by the fan's tag, so the Annotate column shows which visitor picked which line, and the gutter counts how often each line fired in the fight.

![A new title: the fan's line goes in, named in Annotate](media/title_result.png)
