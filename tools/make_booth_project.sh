#!/bin/sh
# Booth project for the IDE frame: a folder named accept-or-reject with git on main, so the toolbar shows
# "accept-or-reject" and "main" (review r4: the sandbox showed "booth_proj47"). Usage: tools/make_booth_project.sh <parent-dir> [bot.js]
set -e
[ -n "$1" ] || { echo "usage: $0 <parent-dir> [bot.js]"; exit 1; }
P="$1/accept-or-reject"
[ -e "$P" ] && { echo "exists: $P"; exit 1; }
mkdir -p "$P"
if [ -n "$2" ]; then cp "$2" "$P/bot.js"; fi   # without a bot the plugin writes the starter champion itself
printf ".aor/\n" > "$P/.gitignore"
git -C "$P" init -q -b main
git -C "$P" add -A
git -C "$P" -c user.name="Accept or Reject" -c user.email="booth@localhost" commit -q -m "Booth champion"
echo "$P"
echo "run with -PaorHome=$(cd "$(dirname "$0")/.." && pwd)/arena (the booth folder has no arena/; without it every pair fails: 08.12 r5 run)"
