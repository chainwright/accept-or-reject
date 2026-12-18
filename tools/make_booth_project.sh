#!/bin/sh
# Booth project for the IDE frame: a folder named accept-or-reject, so the toolbar shows "accept-or-reject" (review r4: the
# sandbox showed "booth_proj47"). Usage: tools/make_booth_project.sh <parent-dir> [bot.js]
# No .git here: the game makes the booth's repository itself (BoothGit, on main) and commits every title as the fan who took it,
# starting from the starter as KAI. A .git made by this script looked like someone else's repository, so BoothGit left it alone
# and no title was ever committed (review r9: booth git log = this script's commit only, no Annotate, no h= on the cards).
# The branch name shows in the toolbar from the first title on.
set -e
[ -n "$1" ] || { echo "usage: $0 <parent-dir> [bot.js]"; exit 1; }
P="$1/accept-or-reject"
[ -e "$P" ] && { echo "exists: $P"; exit 1; }
mkdir -p "$P"
if [ -n "$2" ]; then cp "$2" "$P/bot.js"; fi   # without a bot the plugin writes the starter champion itself
echo "$P"
echo "run with -PaorHome=$(cd "$(dirname "$0")/.." && pwd)/arena (the booth folder has no arena/; without it every pair fails: 08.12 r5 run)"
