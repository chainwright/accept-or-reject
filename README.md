# Accept or Reject

A booth game that runs inside IntelliJ IDEA. Junie writes two changes to the champion bot's code. The visitor accepts one with the A or B key, and the IDE plays the fight on the TV, lighting up the line of code behind every move. Win, and your line goes into the champion's code with your initials next to it. Every visitor walks away with a card on their phone through a QR code.

No coding needed to play: each change comes with one plain sentence, like "Shield when near and the enemy is ready to attack."

Short on time? [Five minutes with the game](JUDGES.md).

How Junie writes and we test every pair, with the numbers behind it: [AI_SHOWCASE.md](AI_SHOWCASE.md).

## Run it

You need:

- Node.js 20 or newer (the arena and the pair maker are plain Node, no packages)
- a JDK 21 or newer for Gradle; Gradle downloads IntelliJ IDEA 2026.2.5 for the plugin by itself
- optional: the Junie CLI and a Junie token, for live pairs (see below)

```bash
git clone https://github.com/chainwright/accept-or-reject
cd accept-or-reject/plugin
mkdir -p /tmp/booth            # an empty folder becomes the booth project; the starter bot.js is written into it
./gradlew runIde -PaorHome=$PWD/../arena -PaorProject=/tmp/booth
```

IntelliJ goes full screen with the arena open. Press Space to start a round, then A or B to accept a change. M turns the sound off, and Cmd+Q (Alt+F4 on Windows) quits as usual.

Add `-PaorAutoplay=6` to watch it play six visitors by itself. At a real booth add `-PaorKiosk=true`: only the game's keys work, and staff get the IDE back with Ctrl+Alt+Shift+Q.

## Live pairs need a Junie token

The screen always says where the two changes came from:

| Label | Where the pair came from | What it needs |
|---|---|---|
| LIVE | Junie wrote it just now for this champion | `junie` on the PATH and `JUNIE_TOKEN` set |
| CACHED | Junie wrote it in an earlier live run (the reserve in `arena/cache`, which every live run adds to); the arena moved it onto this champion and tested it again | nothing |
| AUTO | the arena tried small one-line changes and picked one that wins and one that loses | nothing |

Without a token every pair is CACHED or AUTO, which is also what happens when the booth Wi-Fi drops: before each pair the lane checks for a network, and without one it goes straight to the reserve instead of waiting for Junie's 45-second limit ([arena/offline_test.js](arena/offline_test.js)). The game stays fully playable offline. To get live pairs:

```bash
export JUNIE_TOKEN=<your token>
./gradlew runIde -PaorHome=$PWD/../arena -PaorProject=/tmp/booth
```

Between visitors the right pane shows Junie's session for the next pair as it happens: the scouting of the champion, the two Junie runs, the moment each run writes `bot_A.js` and `bot_B.js`, the five test fights, the two changed lines themselves (without saying which is A, so the pane never gives the winner away), and, in one grey line, how many drafts were not used. The first run whose pair passes the checks is taken and the other is stopped. Junie gets low reasoning effort both as a flag and as `JUNIE_EFFORT` in its environment: with the flag alone most runs sat on one model request until the limit (a small bench on 19 December, [bench/effort_2026-12-19.txt](bench/effort_2026-12-19.txt): 0 of 4 preparations ended inside 45 seconds with the flag alone, 4 of 4 in 18 to 20 seconds with the variable added, 2 of them live; we do not know why the flag alone was not enough). A run that sits quiet on one request for 16 seconds with its pair unwritten is started again once (runs that did write a pair went quiet for at most 13.9 seconds in 93 sessions on 19 December: [bench/junie_quiet.py](bench/junie_quiet.py), output in [bench/junie_quiet_2026-12-19.txt](bench/junie_quiet_2026-12-19.txt)). Three IDE runs on 19 December with both changes, 9 pairs each: in the first, 7 of 9 pairs were live (17 to 45 seconds) and twice no usable live pair came within the 45-second limit ([lane log](bench/lane_fix_run8_2026-12-19.txt)); in the second (build 7388deb), 6 of 9 were live (15 to 41 seconds) and a cached pair was used three times: once Junie hit the 45-second limit, once both runs repeated the last pair, and once one run's pick did not change the outcome and the other run's two changes did the same thing ([lane log](bench/lane_r10b_2026-12-19.txt)); in the third (build 9d5546c), 5 of 9 were live (14 to 23 seconds) and a cached pair was used four times: three times no usable live pair came within the 45-second limit (files missing, or picks that changed nothing), and once both runs wrote a line that barely fired ([lane log](bench/lane_r10c_2026-12-19.txt)). Every cached pair is labelled CACHED on screen. The token reaches Junie as `JUNIE_API_KEY` in its environment, never on its command line. While Junie writes, during the result screen and the replay, the strip at the bottom of the booth shows the line Junie just wrote ("bot_B.js: me.near && me.hp < 21 ? 'retreat' :") the moment each file exists. Junie's CLI reports finished steps rather than tokens, so this is the file as written, not a typing animation.

Every pair, live or not, is checked before a visitor sees it: each side changes exactly one line, the two changes do different things, and whether the pick decides the fight in at least 2 of 5 test fights. A pair where it doesn't is shown only when nothing better exists; if the champion beat both sides in the tests, the screen says so. A change that would just stand still, or whose line barely fires, ranks below every livelier pair and is shown only when nothing better exists.

## How a fight works

Each bot is a chain of `condition ? 'action' :` lines, read top to bottom every tick, 10 ticks a second, 20 seconds at most. Actions: forward, retreat, attack, dodge, shield. A champion that keeps its title gets a little tired (8 hp per defence, up to 6), so no one reigns all day. If 5 seconds pass without a blow, sudden death starts: shields, dodges and retreats stop working, and each bot falls through to its own next line.

When a new champion is crowned, branches that can never fire (a condition already handled higher up) are removed, so the code on the TV stays short.

## The Living Champion

The crowd writes one bot all day. Every line a fan brings in keeps the fan's tag in the champion's code, and the header counts them ("4 lines by 4 fans"). A line that gets knocked out moves to the OUT strip under the code, with the time it entered and left. When a new title changes a line in place, the old fan's tag is struck out in the code ("OUT · LEO · held 4 min"); when the new line is inserted above the old ones (most titles), nothing is struck, since the old line is still there: the tag says "NOW ABOVE LEO". Either way the beat repeats at twice the code size under the new line for a few seconds, so it reads from across the room. After a defence the visitor's own card strikes out their line, since it did not make it into the code.

The booth folder is also a git repository the game sets up on the first title (only if the folder is not a repository already): each new title is a commit of `bot.js` with the fan's tag as the author. After every new title the champion editor turns on IntelliJ's Annotate column by itself, so the TV shows who wrote each line; `git log bot.js` shows the same history.

## What's in the repo

- `plugin/`: the IntelliJ plugin (Kotlin): booth screen, editors, fight playback, result card, QR
- `arena/arena.js`: the fight engine, one call per bot per tick, each in its own Node `vm` context with a time budget (isolated, not a security sandbox: run bots you trust)
- `arena/lane.js`: asks Junie for two changes, tests them, falls back to the reserve or to the arena's own pairs
- `card/`: the phone card the QR opens (one static page; the card is drawn from the link, nothing is stored)
- `bench/`: the break-it bench, 204 hostile and long-run cases, last run on 19 December (`node bench/bench.js`, results and what failed in `bench/RESULTS.md`)

## License

MIT, see [LICENSE](LICENSE). The JetBrains Mono font in `card/fonts/` is under the SIL Open Font License (`card/fonts/OFL.txt`).
