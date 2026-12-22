#!/bin/bash
# Film take driver (SCRIPT_v9 Production 2). Runs the scripted 4K autoplay take until one stays on script, at most N tries.
# A round off script logs "AOR film: RETAKE" and the IDE exits; this script deletes that try's frames and runs again.
# Usage: tools/film_take.sh <out-root> <tries> "<film script>"   (JUNIE_TOKEN must be exported; the plugin refuses without it)
# Example: tools/film_take.sh /tmp/takes 8 "AMY-,ZOE+SHIELD,BEN-,CAL-,MAY+KEEP:ZOE,DAN-FIRE:ZOE"  (rules: FilmScript KDoc)
set -u
OUT=$1; TRIES=$2; FILM=$3
REPO="$(cd "$(dirname "$0")/.." && pwd)"
ROUNDS=$(echo "$FILM" | tr ',' '\n' | grep -c .)
# the wall view's empty name cell: 2.6 s so the camera push (0.8) and settle (0.8) run over real empty frames before the 1.0-s hold
# (film review r11, 12 P1-1); AOR_WALL_STAMP_MS overrides it, the plugin clamps it to 500..4000
STAMP=${AOR_WALL_STAMP_MS:-2600}
# rounds whose pair must be written LIVE (1-based; default 2 = ZOE): a CACHED pair there ends the try at once, and so does an AUTO pair
# in any round (21.12: ZOE's pair came from the cache and the try would have run 15 more minutes for nothing)
LIVE_ROUNDS=${AOR_LIVE_ROUNDS:-2}
bad_pair() {
  local lane="$1/proj/.aor/lane.log" r src; [ -f "$lane" ] || return 1
  if grep -q '"source":"AUTO"' "$lane"; then echo "an AUTO pair"; return 0; fi
  for r in $LIVE_ROUNDS; do
    src=$(sed -n "${r}p" "$lane" | sed -n 's/.*"source":"\([A-Z]*\)".*/\1/p')
    if [ -n "$src" ] && [ "$src" != LIVE ]; then echo "round $r pair is $src, not LIVE"; return 0; fi
  done
  return 1
}
# the story is on tape once the champion met ZOE's line and it fired; rounds after that are extra titles for the Git log
# (21.12: an AUTO pair in extra round 9 deleted a take whose fire, 20 shields in round 7, was the shot we had waited for)
story_done() { grep -qE "AOR film: round [0-9]+ [A-Z]+ checks .*fired=[1-9]" "$1/run.log"; }
[ -n "${JUNIE_TOKEN:-}" ] || { echo "JUNIE_TOKEN not set"; exit 2; }
mkdir -p "$OUT"
for i in $(seq 1 "$TRIES"); do
  T="$OUT/try$i"; mkdir -p "$T/proj" "$T/shots" "$T/frames"
  echo "$(date +%H:%M:%S) try $i start"
  (cd "$REPO/plugin" && ./gradlew runIde --offline --no-configuration-cache -PaorAutoplay="$ROUNDS" -PaorKiosk=true -PaorFrame=ide \
     -PaorShots="$T/shots" -PaorProject="$T/proj" -PaorHome="$REPO/arena" -PaorEndwait=3 \
     -PaorRecord="$T/frames" -PaorRecordMs=41 -PaorRecordScale=2 "-PaorFilm=$FILM" -PaorWallStampMs="$STAMP" > "$T/run.log" 2>&1) &
  GP=$!
  while kill -0 "$GP" 2>/dev/null; do
    if grep -qE "autoplay: done|AOR film: RETAKE|refusing the film|Plugin to blame: Accept or Reject" "$T/run.log"; then break; fi
    if WHY=$(bad_pair "$T"); then echo "AOR film: RETAKE $WHY" >> "$T/run.log"; break; fi
    sleep 3
  done
  sleep 3; pkill -f aor.autoplay; wait "$GP" 2>/dev/null
  if grep -q "autoplay: done" "$T/run.log" || story_done "$T"; then
    grep -q "autoplay: done" "$T/run.log" || echo "ended early in an extra round: $(grep 'AOR film: RETAKE' "$T/run.log" | sed 's/.*DevAutoplay - //' | head -1)"
    echo "$(date +%H:%M:%S) try $i ON SCRIPT: $T"; grep "AOR film" "$T/run.log" | sed 's/.*DevAutoplay - //'
    exit 0
  fi
  echo "$(date +%H:%M:%S) try $i off script: $(grep -E 'AOR film: RETAKE|refusing|Plugin to blame: Accept or Reject' "$T/run.log" | sed 's/.*DevAutoplay - //' | head -1)"
  rm -rf "$T/frames"
done
echo "no take on script after $TRIES tries"; exit 1
