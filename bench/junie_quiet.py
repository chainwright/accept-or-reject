"""How long does a Junie run that DID write a pair go quiet? Backs STALL_MS in arena/lane.js.
Reads Junie's own session logs (JUNIE_HOME/sessions/*/{summary.json,events.jsonl}) for the booth's temp projects (aor-*) on one
local date; a session "wrote a pair" when its events name both bot_A.js and bot_B.js. Prints the longest gap between two events per
such session and the overall max / 90th percentile. Usage: python3 bench/junie_quiet.py 2026-12-19"""
import json, os, sys, datetime, pathlib
day = sys.argv[1]
root = pathlib.Path(os.environ.get('JUNIE_HOME', pathlib.Path.home() / '.junie')) / 'sessions'
gaps = []
for d in sorted(root.iterdir()):
    try:
        sm = json.loads((d / 'summary.json').read_text())
        if '/aor-' not in sm.get('projectDir', ''): continue
        if datetime.datetime.fromtimestamp(sm['createdAt'] / 1000).strftime('%Y-%m-%d') != day: continue
        raw = (d / 'events.jsonl').read_text()
    except Exception:
        continue
    if 'bot_A.js' not in raw or 'bot_B.js' not in raw: continue
    ts = [json.loads(l)['timestampMs'] for l in raw.splitlines() if l.strip()]
    g = max((b - a for a, b in zip(ts, ts[1:])), default=0) / 1000
    gaps.append((g, d.name))
gaps.sort()
for g, n in gaps: print(f'{g:6.1f} s  {n}')
if gaps:
    p90 = gaps[int(0.9 * (len(gaps) - 1))][0]
    print(f'\n{len(gaps)} sessions that wrote a pair on {day}; longest quiet gap {gaps[-1][0]:.1f} s; 90 % under {p90:.1f} s')
