# Five minutes with Accept or Reject

Category 3, Event Mini Game. A booth game that runs inside IntelliJ IDEA: Junie writes two changes to the champion's code, a fan accepts one, and a win puts the fan's name on that line.

## If you have one minute

Play ZOE's round in your browser: **https://automate-ai.live/aor/play/**. Nothing to install. You pick one of Junie's two changes. Take the shield, as ZOE did, and it's the fight from [our video](https://youtu.be/gtftEgZZfDQ), blow for blow. Then your letters go on the line that won. The game itself runs in IntelliJ IDEA.

## If you have five, after the first download

On a Mac, with Node.js 20 and a JDK 21, or newer. No Junie token: without one you play on pairs Junie wrote earlier (CACHED), or now and then on one the arena made (AUTO).

```bash
git clone https://github.com/chainwright/accept-or-reject
cd accept-or-reject/plugin
mkdir -p /tmp/booth
./gradlew runIde -PaorHome=$PWD/../arena -PaorProject=/tmp/booth
```

The first launch downloads IntelliJ IDEA, so start it before you read on. The game opens full screen by itself.

1. Press Space, then A or B. You have ten seconds.
2. Take your hands off. The line that fires lights up in the code while the bots fight.
3. If you win, type three letters. Your line goes into `bot.js` and the Annotate column opens.
4. Run `git -C /tmp/booth log --format='%h %an %s' bot.js`. You're an author.
5. Play again. Now the champion is you.

Add `-PaorAutoplay=6` to watch six visitors play instead.

No time for the IDE? `node arena/offline_test.js` from the repo root prepares and tests one pair as if there were no network, in a few seconds.

## Where each criterion is answered

| Criterion | Open this |
|---|---|
| Technological Implementation | `arena/lane.js` starts two Junie runs per visitor and tests every pair before it is shown; a pair that doesn't decide the fight is a last resort. `plugin/` is the IntelliJ plugin: real editors, gutter counts, Annotate, a git commit per title. |
| Design | The steps above. One key to pick, three letters to sign, a card on your phone at the end. |
| Potential Impact | Whoever won last is the next opponent, so the booth changes all day without anyone writing new content. See [The Living Champion](README.md#the-living-champion). |
| Quality of the Idea | The crowd picks the champion's lines, one accepted change at a time, and the code says who picked what. |
| Presentation | The video. Its pairs, fights and commits are real: ZOE's is `c87b35e` in the filmed booth's own repository, the one the game makes. |
| Bonus, AI workflow story | [AI_SHOWCASE.md](AI_SHOWCASE.md): what Junie got wrong, what we changed, and the logs. |

## Numbers and where they come from

| Number | Source |
|---|---|
| 18 of 27 pairs written live in three logged runs, the rest CACHED | [first](bench/lane_fix_run8_2026-12-19.txt), [second](bench/lane_r10b_2026-12-19.txt), [third](bench/lane_r10c_2026-12-19.txt) |
| 224 break-it cases | [bench/RESULTS.md](bench/RESULTS.md) |
| Junie finishing inside the limit: 0 of 4 before the effort fix, 3 of 4 after | [bench/effort_2026-12-19.txt](bench/effort_2026-12-19.txt) |
| Screens tested online with 14 people | [bench/playtest_2026-12.md](bench/playtest_2026-12.md) |
| Model choice, five setups, three runs each | [bench/models_2026-12-07.txt](bench/models_2026-12-07.txt) |
