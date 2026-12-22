#!/usr/bin/env python3
"""Recorder frames (-PaorRecord=<dir>) -> a constant-frame-rate MP4 at real speed.

The recorder writes f00000.jpg... and frames.txt ("<n> <paint time ms>"). Frames do not come at an exact rate
(about 21 fps at -PaorRecordScale=2), so each frame is held for the time until the next one and ffmpeg resamples to --fps.
Frames of another size (the start-up window, the initials dialog: the recorder paints the active window) are left out and the
last full frame is held: ffmpeg takes the output size from the first frame, so one small frame would shrink the whole video.
usage: tools/frames_to_video.py <frames dir> <out.mp4> [--fps 24] [--from N] [--to N]
"""
import argparse, collections, os, subprocess, tempfile
from PIL import Image

ap = argparse.ArgumentParser()
ap.add_argument("dir"); ap.add_argument("out")
ap.add_argument("--fps", type=int, default=24)
ap.add_argument("--from", dest="a", type=int, default=0); ap.add_argument("--to", dest="b", type=int, default=None)
o = ap.parse_args()
rows = [tuple(map(int, l.split())) for l in open(os.path.join(o.dir, "frames.txt")) if l.strip()]
rows = [r for r in rows if r[0] >= o.a and (o.b is None or r[0] <= o.b) and os.path.exists(os.path.join(o.dir, "f%05d.jpg" % r[0]))]
sizes = {n: Image.open(os.path.join(o.dir, "f%05d.jpg" % n)).size for n, _ in rows}
main = collections.Counter(sizes.values()).most_common(1)[0][0]
skipped = len(rows); rows = [r for r in rows if sizes[r[0]] == main]; skipped -= len(rows)
with tempfile.NamedTemporaryFile("w", suffix=".txt", delete=False) as lst:
    for (n, t), nxt in zip(rows, rows[1:] + [None]):
        lst.write("file '%s'\n" % os.path.abspath(os.path.join(o.dir, "f%05d.jpg" % n)))
        lst.write("duration %.3f\n" % (((nxt[1] - t) if nxt else 1000 // o.fps) / 1000))
    lst.write("file '%s'\n" % os.path.abspath(os.path.join(o.dir, "f%05d.jpg" % rows[-1][0])))
subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "concat", "-safe", "0", "-i", lst.name,
                "-vf", "fps=%d,format=yuv420p" % o.fps, "-c:v", "libx264", "-crf", "16", "-preset", "slow", o.out], check=True)
os.unlink(lst.name)
print("%s: %dx%d, %d frames, %.1f s, first frame at %d ms, %d of another size held over" % (o.out, main[0], main[1], len(rows), (rows[-1][1] - rows[0][1]) / 1000, rows[0][1], skipped))
