"""Class E of the break-it bench: render card/index.html for each QR payload in headless Chromium at 390 px.

usage: python3 card_check.py <card/index.html> <cards.json>
cards.json: [{name, url, expect: {tag, verdict}}] where url is the full QR text (https://automate-ai.live/aor/#...).
The page draws on a canvas, so every fillText call is recorded; a case fails on a page error, a raw %-escape, 'undefined',
'NaN' or 'null' in any drawn text, a missing tag, a picture that is not 1080x1350, or a horizontal scroll at 390 px.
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
window.__texts = [];
const f = CanvasRenderingContext2D.prototype.fillText;
CanvasRenderingContext2D.prototype.fillText = function (t, ...a) { window.__texts.push(String(t)); return f.call(this, t, ...a); };
"""
BAD = re.compile(r"%[0-9A-Fa-f]{2}|\bundefined\b|\bNaN\b|\bnull\b|�")
out = []
with sync_playwright() as p:
    b = p.chromium.launch()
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
        except Exception as e:  # noqa: BLE001 - a render that never finishes is a failure of the case
            why = "render failed: " + str(e)[:150]
        out.append({"name": c["name"] + " renders on a 390-px phone", "ok": not why, "why": why})
        pg.close()
    b.close()
print("CARD_JSON " + json.dumps(out))
