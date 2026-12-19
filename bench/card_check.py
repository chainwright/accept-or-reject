"""Class E of the break-it bench: render card/index.html for each QR payload in headless Chromium at 390 px.

usage: python3 card_check.py <card/index.html> <cards.json>
cards.json: [{name, url, expect: {tag, verdict}}] where url is the full QR text (https://automate-ai.live/aor/#...).
The page draws on a canvas, so every fillText call is recorded; a case fails on a page error, a raw %-escape, 'undefined',
'NaN' or 'null' in any drawn text, a missing tag, a picture that is not 1080x1350, or a horizontal scroll at 390 px,
or two different texts drawn on top of each other (review r8 B: the card had a visible overlap; each fillText's box is
measured in canvas pixels with its font, align, baseline and transform, and any two boxes of different texts that
intersect by more than 2 px both ways fail the case).
"""
import json
import pathlib
import re
import sys

from playwright.sync_api import sync_playwright

page_path, cards_path = sys.argv[1], sys.argv[2]
base = pathlib.Path(page_path).resolve().as_uri()
cards = json.loads(pathlib.Path(cards_path).read_text())
HOOK = """
window.__texts = []; window.__boxes = [];
const f = CanvasRenderingContext2D.prototype.fillText;
CanvasRenderingContext2D.prototype.fillText = function (t, x, y, ...a) {
  const s = String(t); window.__texts.push(s);
  try {
    const m = this.measureText(s), tr = this.getTransform();
    const w = m.width, asc = m.actualBoundingBoxAscent, desc = m.actualBoundingBoxDescent;
    let x0 = x; if (this.textAlign === 'center') x0 = x - w / 2; else if (this.textAlign === 'right' || this.textAlign === 'end') x0 = x - w;
    const y0 = y - asc, y1 = y + desc;
    // only plain scale + translate transforms are compared (a rotated word is a deliberate effect)
    if (s.trim() && Math.abs(tr.b) < 1e-6 && Math.abs(tr.c) < 1e-6)
      window.__boxes.push({ t: s, x0: tr.a * x0 + tr.e, x1: tr.a * (x0 + w) + tr.e, y0: tr.d * y0 + tr.f, y1: tr.d * y1 + tr.f, c: this.canvas.width });
  } catch (e) {}
  return f.call(this, t, x, y, ...a);
};
// the A/B keycap tiles (square round rects, 100-200 px): no text may cross their edge (review r8 ADV-05-4)
window.__keys = [];
const rrc = CanvasRenderingContext2D.prototype.roundRect;
CanvasRenderingContext2D.prototype.roundRect = function (x, y, w, h, ...a) {
  try { const tr = this.getTransform(); if (w === h && w >= 100 && w <= 200 && this.canvas.width === 1080) window.__keys.push({ x0: tr.a * x + tr.e, x1: tr.a * (x + w) + tr.e, y0: tr.d * y + tr.f, y1: tr.d * (y + h) + tr.f }); } catch (e) {}
  return rrc.call(this, x, y, w, h, ...a);
};
"""
BAD = re.compile(r"%[0-9A-Fa-f]{2}|\bundefined\b|\bNaN\b|\bnull\b|�")
out = []
with sync_playwright() as p:
    try: b = p.chromium.launch()
    except Exception: b = p.chromium.launch(channel="chrome")   # no bundled browser: the system Chrome (19.12)
    ctx = b.new_context(viewport={"width": 390, "height": 844}, device_scale_factor=2)
    ctx.add_init_script(HOOK)
    for c in cards:
        frag = c["url"].split("#", 1)[1] if "#" in c["url"] else ""
        pg = ctx.new_page()
        errors = []
        pg.on("pageerror", lambda e: errors.append(str(e)))
        pg.on("console", lambda m: errors.append(m.text) if m.type == "error" and "Failed to load resource" not in m.text else None)
        why = ""
        try:
            pg.goto(base + "#" + frag)
            pg.wait_for_function("document.getElementById('pic').naturalWidth > 0", timeout=10000)
            texts = pg.evaluate("window.__texts")
            size = pg.evaluate("[document.getElementById('pic').naturalWidth, document.getElementById('pic').naturalHeight]")
            scroll = pg.evaluate("document.documentElement.scrollWidth")
            boxes = [bx for bx in pg.evaluate("window.__boxes") if bx["c"] == 1080]   # the card picture only
            clash = None
            for i, a in enumerate(boxes):
                for bb in boxes[i + 1:]:
                    if a["t"] == bb["t"]:
                        continue   # the same text twice is a shadow, not a clash
                    ox = min(a["x1"], bb["x1"]) - max(a["x0"], bb["x0"]); oy = min(a["y1"], bb["y1"]) - max(a["y0"], bb["y0"])
                    if ox > 2 and oy > 2:
                        clash = (a["t"][:40], bb["t"][:40], round(ox), round(oy)); break
                if clash:
                    break
            for k in pg.evaluate("window.__keys"):
                for bx in boxes:
                    inside = bx["x0"] >= k["x0"] and bx["x1"] <= k["x1"] and bx["y0"] >= k["y0"] and bx["y1"] <= k["y1"]
                    ox = min(bx["x1"], k["x1"]) - max(bx["x0"], k["x0"]); oy = min(bx["y1"], k["y1"]) - max(bx["y0"], k["y0"])
                    if not inside and ox > 2 and oy > 2 and not clash:
                        clash = (bx["t"][:40], "the keycap tile", round(ox), round(oy))
            bad = [t for t in texts if BAD.search(t)]
            tag = c.get("expect", {}).get("tag")
            if errors:
                why = "page error: " + errors[0][:150]
            elif bad:
                why = "drawn text shows " + repr(bad[0][:80])
            elif tag and not any(tag in t for t in texts):
                why = f"tag {tag!r} not drawn"
            elif c.get("expect", {}).get("text") and not any(c["expect"]["text"] in t for t in texts):
                why = f"expected text {c['expect']['text']!r} not drawn: {texts[:12]}"
            elif c.get("expect", {}).get("absent") and any(c["expect"]["absent"] in t for t in texts):
                why = f"text {c['expect']['absent']!r} drawn but must not be"
            elif size != [1080, 1350]:
                why = f"picture {size}"
            elif scroll > 390:
                why = f"horizontal scroll {scroll}px at 390"
            elif clash:
                why = f"texts overlap: {clash[0]!r} and {clash[1]!r} by {clash[2]}x{clash[3]} px"
        except Exception as e:  # noqa: BLE001 - a render that never finishes is a failure of the case
            why = "render failed: " + str(e)[:150]
        out.append({"name": c["name"] + " renders on a 390-px phone", "ok": not why, "why": why})
        pg.close()
    b.close()
print("CARD_JSON " + json.dumps(out))
