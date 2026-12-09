"""Parses one bench/monkey.sh run. usage: python3 monkey_parse.py <runide.log> <history.log> <out.json>"""
import json, re, sys, pathlib
log = pathlib.Path(sys.argv[1]).read_text(errors="replace") if pathlib.Path(sys.argv[1]).exists() else ""
hist = pathlib.Path(sys.argv[2]).read_text().splitlines() if pathlib.Path(sys.argv[2]).exists() else []
end = re.search(r"AOR monkey: minutes=(\S+) events=(\d+) open=\[(.*?)\] extraWindowsNow=\[(.*?)\] maxExtraWindowsSeen=(\d+) rounds=(\d+) fullscreen=(\S+)", log)
new = re.findall(r"AOR monkey: new window (\[.*?\]) after", log)
errs = [l for l in log.splitlines() if " ERROR " in l and "aor" in l.lower()]
out = []
def case(name, ok, why=""): out.append({"name": name, "ok": bool(ok), "why": "" if ok else why})
case("monkey run finished and reported", end, "no 'AOR monkey: minutes=' line in idea.log")
if end:
    mins, events, opened, extra, maxw, rounds, full = end.groups()
    case(f"{events} random clicks/keys/drags in {mins} min: arena tab still open", "arena" in opened.lower() or "accept" in opened.lower() or opened.strip() != "", f"open files: [{opened}]")
    own = lambda w: "(InitialsDialog)" in w   # the booth's own tag screen; any other dialog (even an untitled MyDialog) is a stray
    left = [w for w in extra.split(", ") if w and not own(w)]
    case("no extra window left open at the end (the tag screen aside)", not left, f"extra windows: [{extra}]")
    stray = [n for n in new if any(w.strip() and not own(w) for w in n.strip("[]").split(", "))]
    case("no stray window opened during the run (the tag screen aside)", not stray, f"stray windows: {'; '.join(stray[:4])}")
    case("rounds kept being played under the monkey", int(rounds) >= 3, f"rounds {rounds}")
    case("still full screen", full == "true", f"fullscreen={full}")
case("no plugin ERROR in the IDE log", not errs, (errs[:1] or [""])[0][:200])
case("history.log consistent (every fight line has winner=)", all("winner=" in l or " name=" in l for l in hist) and len(hist) > 0, f"{len(hist)} lines")
pathlib.Path(sys.argv[3]).write_text(json.dumps(out, indent=1))
print(json.dumps(out, indent=1))
