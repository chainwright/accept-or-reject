#!/usr/bin/env python3
"""Playtest numbers from the booth's own logs (our build notes, metrics 1-5).
usage: python3 tools/playtest_report.py <project>/.aor [more .aor dirs...]"""
import re, sys, statistics, pathlib

def fields(line):
    return dict(re.findall(r'(\w+)=(\S+)', line))

rounds = []
for d in sys.argv[1:]:
    h = pathlib.Path(d) / 'history.log'
    if h.exists():
        rounds += [fields(l) for l in h.read_text().splitlines() if 'winner=' in l]
if not rounds:
    sys.exit('no rounds found')

n = len(rounds)
pct = lambda k, total: f"{k}/{total} = {100 * k / total:.0f}%" if total else "n/a"
print(f"rounds: {n}")
print(f"1 understood (pressed A/B before time ran out): {pct(sum(r.get('timed_out') == 'false' for r in rounds), n)}")
ms = [int(r['decide_ms']) for r in rounds if r.get('decide_ms', '').isdigit()]
print(f"2 decision time, median: {statistics.median(ms) / 1000:.1f} s" if ms else "2 decision time: n/a")
scored = [r for r in rounds if r.get('matters') == 'true' and r.get('wa', '-') != '-' and r.get('wb', '-') != '-' and r['wa'] != r['wb']]
better = [r for r in scored if (r['pick'] == 'A') == (float(r['wa']) > float(r['wb']))]
print(f"3 visitor picked the better side: {pct(len(better), len(scored))}; better side won: {pct(sum(r['winner'] == 'challenger' for r in better), len(better))}")
print(f"4 title changed: {pct(sum(r['winner'] == 'challenger' for r in rounds), n)}")
src = {}
for r in rounds:
    src[r.get('source', '?')] = src.get(r.get('source', '?'), 0) + 1
print("5 pair source: " + ", ".join(f"{k} {pct(v, n)}" for k, v in sorted(src.items())))
print(f"  standoffs: {sum(r.get('reason') == 'standoff' for r in rounds)}, shutouts (challenger 0 hp, champion untouched): "
      f"{sum(r.get('hp', '').endswith('/0') and r.get('hp', '').startswith('150/') for r in rounds)}")
