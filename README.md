# Accept or Reject

A booth game that runs inside IntelliJ IDEA. Junie writes two changes to the champion bot's code. The visitor accepts one with the A or B key, and the IDE plays the fight on the TV, lighting up the line of code behind every move. Win, and your line goes into the champion's code with your initials next to it. Every visitor walks away with a card on their phone through a QR code.

No coding needed to play: each change comes with one plain sentence, like "Shield when near and the enemy is ready to attack."

Watch the film: https://youtu.be/gtftEgZZfDQ (2:39). Short on time? [Five minutes with the game](JUDGES.md).

How Junie writes and we test every pair, with the numbers behind it: [AI_SHOWCASE.md](AI_SHOWCASE.md).

## Play one round in your browser

**https://automate-ai.live/aor/play/**: about a minute, nothing to install. You get the choice ZOE gets in [our video](https://youtu.be/gtftEgZZfDQ). Take the shield, as she did, and it's the same fight, blow for blow. The game itself is the IntelliJ plugin below.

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

IntelliJ goes full screen with the arena open. Press Space to start a round, then A or B to accept a change. M turns the sound off, and Cmd+Q quits as usual.

The commands are for macOS, where the game was built and tested.

Add `-PaorAutoplay=6` to watch it play six visitors by itself. At a real booth add `-PaorKiosk=true`: only the game's keys work, and staff get the IDE back with Ctrl+Alt+Shift+Q.

## Live pairs need a Junie token

The screen always says where the two changes came from:

| Label | Where the pair came from | What it needs |
|---|---|---|
| LIVE | Junie wrote it just now for this champion | `junie` on the PATH and `JUNIE_TOKEN` set |
| CACHED | Junie wrote it in an earlier live run (the reserve in `arena/cache`, which live pairs that pass the checks are added to, newest 40 kept); the arena moved it onto this champion and tested it again | nothing |
| AUTO | the arena tried small one-line changes itself and kept the best pair it found | nothing |

Without a token every pair is CACHED or AUTO, which is also what happens when the booth Wi-Fi drops: with a token set, the lane checks for a network before each pair, and without one it goes straight to the reserve instead of waiting for Junie's 45-second limit ([arena/offline_test.js](arena/offline_test.js)). The game stays fully playable offline. To get live pairs:

```bash
export JUNIE_TOKEN=<your token>
./gradlew runIde -PaorHome=$PWD/../arena -PaorProject=/tmp/booth
```

Between visitors the right pane shows Junie's session for the next pair as it happens. In three logged runs of nine rounds, 18 of 27 pairs were live; the rest were CACHED, and the screen said so. How each run went, and what we changed: [bench/LIVE_PAIRS.md](bench/LIVE_PAIRS.md).

Every pair, live or not, is checked before a visitor sees it: each side changes exactly one line, the two changes do different things, and whether the pick matters: over 5 test fights, one side has to win at least 2 more than the other. A weaker pair is shown only when nothing better exists; if the champion beat both sides in the tests, the screen says so. A change that would just stand still, or whose line barely fires, ranks below every livelier pair and is shown only when nothing better exists.

## How a fight works

Each bot is a chain of `condition ? 'action' :` lines, read top to bottom every tick, 10 ticks a second, 20 seconds at most. Actions: forward, retreat, attack, dodge, shield. A champion that keeps its title gets a little tired (8 hp per defence, up to 6), so no one reigns all day. If nobody lands a hit in the first five seconds, sudden death starts: shields, dodges and retreats stop working, and each bot falls through to its own next line. If still nobody hits after three more seconds, the fight ends and the champion keeps the title.

When a new champion is crowned, exact copies of a condition that already stands higher up are removed, so the code on the TV stays short.

## The Living Champion

The crowd picks one bot's lines, all day. Every line a fan brings in keeps the fan's tag in the champion's code, and the header counts them ("4 lines picked by 4 fans"). A line that gets knocked out moves to the OUT strip under the code, with the time it entered and left. When a new title changes a line in place, the old fan's tag is struck out in the code ("OUT · LEO · held 4 min"); when the new line is inserted above the old ones (most titles), nothing is struck, since the old line is still there: the tag says "NOW ABOVE LEO". Either way the beat repeats at twice the code size under the new line for a few seconds, so it reads from across the room. After a defence the visitor's own card strikes out their line, since it did not make it into the code.

The booth folder is also a git repository the game sets up on the first title (only if the folder is not a repository already): each new title is a commit of `bot.js` with the fan's tag as the author. After every new title the champion editor turns on IntelliJ's Annotate column by itself, so the TV shows who wrote each line; `git log bot.js` shows the same history.

## What's in the repo

- `plugin/`: the IntelliJ plugin (Kotlin): booth screen, editors, fight playback, result card, QR
- `arena/arena.js`: the fight engine, one call per bot per tick, each in its own Node `vm` context with a time budget (one context and one time limit per bot)
- `arena/lane.js`: asks Junie for two changes, tests them, falls back to the reserve or to the arena's own pairs
- `card/`: the phone card the QR opens (one static page; the card is drawn from the link, nothing is stored)
- `card/play/`: one round in the browser, https://automate-ai.live/aor/play/. `node card/play/build.js` has the arena play the fights, the page replays them
- `bench/`: the break-it bench, 224 hostile and long-run cases, last run on 22 December (`node bench/bench.js`, results and what failed in `bench/RESULTS.md`)

## License

MIT, see [LICENSE](LICENSE). The JetBrains Mono font in `card/fonts/` is under the SIL Open Font License (`card/fonts/OFL.txt`).
