#!/usr/bin/env python3
"""Recorder frames (-PaorRecord=<dir>) -> a constant-frame-rate MP4 at real speed.

The recorder writes f00000.jpg... and frames.txt ("<n> <paint time ms>"). Frames do not come at an exact rate
(about 21 fps at -PaorRecordScale=2), so each frame is held for the time until the next one and ffmpeg resamples to --fps.
usage: tools/frames_to_video.py <frames dir> <out.mp4> [--fps 24] [--from N] [--to N]
"""
import argparse, os, subprocess, tempfile

ap = argparse.ArgumentParser()
ap.add_argument("dir"); ap.add_argument("out")
ap.add_argument("--fps", type=int, default=24)
ap.add_argument("--from", dest="a", type=int, default=0); ap.add_argument("--to", dest="b", type=int, default=None)
o = ap.parse_args()
rows = [tuple(map(int, l.split())) for l in open(os.path.join(o.dir, "frames.txt")) if l.strip()]
rows = [r for r in rows if r[0] >= o.a and (o.b is None or r[0] <= o.b) and os.path.exists(os.path.join(o.dir, "f%05d.jpg" % r[0]))]
with tempfile.NamedTemporaryFile("w", suffix=".txt", delete=False) as lst:
    for (n, t), nxt in zip(rows, rows[1:] + [None]):
        lst.write("file '%s'\n" % os.path.abspath(os.path.join(o.dir, "f%05d.jpg" % n)))
        lst.write("duration %.3f\n" % (((nxt[1] - t) if nxt else 1000 // o.fps) / 1000))
    lst.write("file '%s'\n" % os.path.abspath(os.path.join(o.dir, "f%05d.jpg" % rows[-1][0])))
subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "concat", "-safe", "0", "-i", lst.name,
                "-vf", "fps=%d,format=yuv420p" % o.fps, "-c:v", "libx264", "-crf", "16", "-preset", "slow", o.out], check=True)
os.unlink(lst.name)
print("%s: %d frames, %.1f s" % (o.out, len(rows), (rows[-1][1] - rows[0][1]) / 1000))
