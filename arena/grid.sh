#!/bin/bash
# balance grid search; output one line per rule set
D=$1; OUT=$2; : > $OUT
for hp in 150 200; do for hc in 0.8 0.9; do for sh in 0 3; do for pa in 2 4; do for co in 15 25; do for dc in 3 5; do
  echo "{\"hp\":$hp,\"hitChance\":$hc,\"shieldHit\":$sh,\"parry\":$pa,\"counter\":$co,\"dodgeCd\":$dc}"
done; done; done; done; done; done | tr "\n" "\0" | xargs -0 -P 8 -I{} node sweep.js $D {} >> $OUT
