# How Junie plays in Accept or Reject

Accept or Reject is a booth game that runs inside IntelliJ IDEA. Two bots fight on the TV. Between rounds a visitor gets two versions of the champion's code, A and B. Each one changes a single line, and the visitor accepts one before the next fight proves whether it was the right call.

Junie writes those two versions, live, at the booth, for whatever bot holds the title right now. When it misses, the booth uses a pair Junie wrote earlier. This page is about how that works, what Junie got wrong, and what we measured along the way. Every number links to the file it comes from.

![A pair Junie wrote a few seconds earlier, offered as A and B](media/junie_pair_offer.png)

## Where Junie sits

The arena (`arena/lane.js`) starts two `junie --task …` runs side by side, each in a temp folder that holds the champion's `bot.js`. The task gives Junie three things:

- how the last fight went,
- a scouting report on the champion,
- the rule: create `bot_A.js` and `bot_B.js`, each one line different from the champion.

The first run whose pair passes the checks below is taken, and the other run is stopped. Runs are cut at 45 seconds. The pair is prepared while the current fight and its result screen play, so a visitor rarely waits for it.

## Every pair is tested before a visitor sees it

A pair from Junie isn't shown just because it exists. The arena checks it first:

- each side changes exactly one line;
- the two sides do different things;
- the pick should matter: it decides the fight in at least 2 of 5 test fights. A pair where it doesn't is a last resort, and if the champion beat both sides in the tests, the screen says so;
- a side that just stands still, or whose new line fires fewer than 3 times, ranks below every livelier pair.

It's the loop a developer has with a test suite. Junie writes the code, the arena runs it and decides whether it's good enough to show.

Between visitors the right pane of the IDE shows Junie's session as it happens: the two runs, the moment each file is written, the five test fights, and the two changed lines (without saying which one is A, so the pane never gives the winner away).

![Junie's session for the next pair, folded once the pair is ready](media/junie_session_pane.png)

## What Junie got wrong, and what we changed

**Safe moves.** Early on Junie kept offering shield, dodge and retreat. All three are safe, and the fights turned into two bots staring at each other. Nobody at a booth wants to watch that. A hard rule that both changes must attack gave 0 live pairs out of 3, so we softened it: both bots keep trading blows, and the losing change loses by attacking at a bad moment, never by waiting. The arena also has sudden death: after 5 seconds without a hit, defence stops working (`arena/arena.js`).

**Runs that went quiet.** On 19 December most runs sat on one model request until the 45-second limit. Passing low reasoning effort as an environment variable as well as the flag fixed it: 0 of 4 preparations finished inside 45 seconds with the flag alone, 4 of 4 in 18 to 20 seconds with both ([bench/effort_2026-12-19.txt](bench/effort_2026-12-19.txt)). We don't know why the flag alone wasn't enough. A run that stays quiet for 16 seconds with its pair unwritten is now started again once; runs that did write a pair never went quiet for longer than 13.9 seconds in 93 sessions ([bench/junie_quiet.py](bench/junie_quiet.py), [output](bench/junie_quiet_2026-12-19.txt)).

## Picking the model

We ran the same task on five setups, three runs each ([bench/models_2026-12-07.txt](bench/models_2026-12-07.txt)). "Usable" means the pair passed the checks above.

| Model / effort | Usable pairs | Time |
|---|---|---|
| gemini-3.8-flash / low | 3 of 3 | 13.3–17.7 s |
| gpt-6.1-terra / none | 3 of 3 | 23.1–25.1 s |
| Junie default | 2 of 3 (one run wrote no file in 60 s) | 14.6–20.4 s (the two usable runs) |
| claude-haiku-5-5 / low | 1 of 3 (twice the pick didn't matter) | 28.8–32.4 s |
| gemini-3.5-flash-lite / minimal | 0 of 3 (changed two lines, or the pick didn't matter) | 9.0–15.7 s |

Of the setups that never failed a check, gemini-3.8-flash was the fastest, so the booth runs it at low effort.

We also tried the tidier setup: the fixed rules in `.junie/guidelines.md`, which Junie loads with `--trust-project`, and only the fight and the scouting report in the task. Junie followed the file fine. It was just slower, 20.8–25.9 s against 12.5–22.0 s, and one pair of three didn't pass ([bench/guidelines_2026-12-09.txt](bench/guidelines_2026-12-09.txt)). So the rules stay in the one task, and the repo has no `.junie` folder.

## How often the pair is really live

Three IDE runs on 19 December, nine pairs each, every pair logged:

| Run | Live pairs | Live pair ready in | Why the others weren't live |
|---|---|---|---|
| [first](bench/lane_fix_run8_2026-12-19.txt) | 7 of 9 | 17–45 s | twice no usable live pair inside 45 s |
| [second](bench/lane_r10b_2026-12-19.txt) (build 7388deb) | 6 of 9 | 15–41 s | the 45-s limit once; both runs repeated the last pair once; picks that changed nothing once |
| [third](bench/lane_r10c_2026-12-19.txt) (build 9d5546c) | 5 of 9 | 14–23 s | no usable live pair inside 45 s three times; a line that barely fired once |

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

## We played our own game on the plugin

On 22 December we turned it around. Junie proposed changes to the booth's own code, and we pressed accept or reject. Each task, answer and diff is in [bench/junie_build](bench/junie_build).

**Accepted.** A pair that doesn't decide the fight used to read "both tried 5× on KAI", the same words a deciding pair gets. Junie traced the text, changed one line and added tests in 67 seconds. We cut three of its test lines, one a repeat and two for a case that can't happen, and kept the rest. The screen now says "both did about the same in tests".

**Then we asked for a review.** Eight files, at most eight findings, proof required. Junie came back with three and listed what it had checked and dropped. All three were real, and our 204-case bench had missed them:

- A visitor who let the initials clock run out was named V, V2, V3 in order of appearance, so visitor 7 could go into the git log as V2.
- The phone card said "KAI CAN HIT" for a line that fires a moment earlier. The booth screen had it right: "ABOUT TO HIT".
- If the arena process crashed, the only message went to a label that was on no screen. The booth just froze on the choice.

**One accepted as proposed, one rejected and redone, one accepted with a request.** For the card, Junie wanted to fall back to raw code. A fan shouldn't have to read that, so we asked for the booth's own words, plus a check that both places now agree: [131 terms, 0 differ](arena/card_cond_check.js). Junie said plainly that it hadn't run the crash screen. We did, in the IDE, with an arena that dies on the second fight. The visitor sees "THE FIGHT DID NOT HAPPEN", and the next key starts a new round with the same visitor number. That run also showed a subline touching the keycaps, and the longer card text pushing Junie's sentence off the card. We fixed both by hand.

The whole round took about ten minutes of Junie's time. It ran on Claude Sonnet through Junie's own-key option, as did the session in our video.

## What we didn't use Junie for

The first two weeks of the plugin, the arena and the result card were not written by Junie. Its part in our own code is the round above. We didn't use JetBrains Air either. Air is a workspace you click through in the IDE, and the booth needs a headless call it can make between rounds.
