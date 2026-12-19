#!/bin/zsh
# Class H of the break-it bench: one 10-minute -Daor.monkey run in the booth frame (-Daor.frame=ide), heavy, run on its own.
# Junie is the stub (bench/stub/junie, synth mode) first on PATH; the arena is a scratch copy, so the repo's reserve cache is not
# touched. Writes bench/monkey_result.json, which bench.js folds into the table. Stops the IDE and the gradle daemon at the end.
set -u
REPO=${0:A:h:h}
S=${AOR_BENCH_TMP:-${TMPDIR:-/tmp}/aor-bench}
MIN=${AOR_MONKEY_MIN:-10}
M=$S/monkey-$(date +%s)
mkdir -p $M/proj
cp -R $REPO/arena $M/arena
export JAVA_HOME=$HOME/.gradle/jdks/eclipse_adoptium-25-aarch64-os_x.2/jdk-25.0.5.1+2/Contents/Home
export PATH=$REPO/bench/stub:$PATH AOR_REPO=$M AOR_STUB_MODE=synth TMPDIR=$M
unset JUNIE_TOKEN
cd $REPO/plugin
./gradlew --offline runIde -PaorAutoplay=200 -PaorFrame=ide -PaorKiosk=true -PaorMonkey=$MIN -PaorEndwait=5 \
  -PaorProject=$M/proj -PaorHome=$M/arena > $M/runide.log 2>&1 &
GPID=$!
# the sandbox IDE's log lines go to the runIde output (there is no idea.log under build/)
LOG=$M/runide.log
for i in {1..$(( (MIN + 8) * 12 ))}; do
  sleep 5
  grep -q "AOR monkey: minutes=" $LOG 2>/dev/null && break
done
sleep 3
pkill -f "aor.monkey=$MIN" ; sleep 3; kill $GPID 2>/dev/null; sleep 2
./gradlew --stop > /dev/null 2>&1
python3 $REPO/bench/monkey_parse.py $M/runide.log $M/proj/.aor/history.log $REPO/bench/monkey_result.json
echo "monkey home: $M"
