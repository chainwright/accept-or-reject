# Review of card/play (index.html, build.js, fights.js)

I checked the fights against the arena and the page's text:
- `node card/play/build.js --check` prints `play: fights match the arena`.
- Line numbers in the fights match the page rows: A and B for the challenger bots, and rows 5–8 for MAY's bot.
- The event semantics (`i:hitN` means i is the attacker) match `pose()` and the pop-ups.
- I found no defect in `fights.js` itself.

The findings below are the ones I could show. They are ordered most harmful first. I have no browser here, so proofs for the page are the quoted code path plus node runs of the exact expressions. The throwaway scripts are in /tmp/junie-review5.

## 1. Letters like `ß` produce a 6-letter tag. Letters outside A–Z are dropped silently, so the person can sign as `YOU` without knowing

File: card/play/index.html:222 (`oninput`) and :224 (`tag = $('tag').value || 'YOU'`).

**What the person sees**
- Someone typing `ßßß` or `ﬀﬀﬀ` gets `SSSSSS` / `FFFFFF`. `maxlength=3` does not apply to a value set by script.
- That six-letter tag goes into the jersey SVG (`T(…, w.tag, 42, …)` in fighters.js), the `.who` badge, `#nB` and the "fired:" line. It overflows the 52–62px badge and the jersey.
- Someone typing `ÖÖÖ`, `ЖЕНЯ` or an emoji sees their letters vanish. They get an empty field, press "Sign your line", and are signed as `YOU`.
- `Ärm` becomes `RM`. `a-b` becomes `AB`, so typing 3 characters costs a letter.

**Steps**
1. Win with A.
2. Type `ßßß` in the field and submit. Or type `ЖЕНЯ` and submit.

**Proof**
```
$ node -e "const f=v=>v.toUpperCase().replace(/[^A-Z0-9]/g,'');
for(const s of ['ßßß','ﬀﬀﬀ','ÖÖÖ','Ärm','ЖЕНЯ','a-b','😀😀'])console.log(JSON.stringify(s),'->',JSON.stringify(f(s)),f(s).length)"
"ßßß" -> "SSSSSS" 6
"ﬀﬀﬀ" -> "FFFFFF" 6
"ÖÖÖ" -> "" 0
"Ärm" -> "RM" 2
"ЖЕНЯ" -> "" 0
"a-b" -> "AB" 2
"😀😀" -> "" 0
```

**Smallest fix:** filter first, then upper-case and cut to 3. An empty result stays `YOU`, which is the existing fallback.
```diff
-$('tag').oninput = e => { e.target.value = e.target.value.toUpperCase().replace(/[^A-Z0-9]/g, ''); };
+$('tag').oninput = e => { e.target.value = e.target.value.replace(/[^A-Za-z0-9]/g, '').toUpperCase().slice(0, 3); };
```
`ß` is removed before upper-casing, so the result is never longer than 3. The field no longer accepts letters outside A–Z. The silent fallback to `YOU` is unchanged.

## 2. If `fights.js` or `fighters.js` is slow or fails to load, the page is dead or stuck for good

File: card/play/index.html:110-111, 116, 114, 209-213, 242.

**What the person sees**
- **`fighters.js` fails (slow, blocked, 404):**
  - Line 116 (`fighterDefs()`) throws a ReferenceError. The script stops before line 242.
  - The A/B buttons are in the static HTML but have no handlers.
  - The page shows KAI's headline and two big buttons, and nothing happens on tap or key.
- **`fights.js` fails:**
  - `F` is `undefined`.
  - Tapping A runs `pick`, which sets `state='fight'`, hides the buttons (`$('pick').hidden = true`) and then throws at `F[k]` (line 213).
  - The person is left on "Hands off. The bots fight on their own." with no buttons, and there is no way out except reloading.
- **Slow network, before the scripts finish:** the buttons are painted by the HTML (the scripts are at the end of the body). Taps do nothing until the scripts run, with no sign they are inactive.

**Steps**
1. Block `fights.js` in DevTools (or serve it with a 404).
2. Open the page and tap A.

**Proof:** code path only, not run in a browser.
```
114: const $ = id => document.getElementById(id), F = window.FIGHTS;   // undefined if fights.js failed
210: if (state !== 'choose') return; state = 'fight'; $('pick').hidden = true; ...
213: if (!await play(F[k], ...   // TypeError: Cannot read properties of undefined; state stays 'fight'
```

**Smallest fix:** disable the buttons in the HTML and enable them once the data is there. Also fail visibly.
```diff
-  <div class="pick" id="pick">
-    <button type="button" id="A" ...
+  <div class="pick" id="pick">
+    <button type="button" id="A" disabled ...
...
-$('A').onclick = () => pick('A'); $('B').onclick = () => pick('B');
+$('A').onclick = () => pick('A'); $('B').onclick = () => pick('B'); $('A').disabled = $('B').disabled = false;
```
With the `fighterDefs()` call guarded so that the same line is reached only if `F` and `fighter` exist:
```diff
-const $ = id => document.getElementById(id), F = window.FIGHTS;
+const $ = id => document.getElementById(id), F = window.FIGHTS;
+if (!F || typeof fighter !== 'function') { document.getElementById('sub').textContent = 'The fights did not load. Reload the page.'; throw new Error('assets missing'); }
```
With this guard the buttons stay disabled, so no `pick` runs and the visitor reads why.

## 3. After a rotation or resize, the fighters stay misplaced on the sign, lost, signed and end screens

File: card/play/index.html:244.

**What the person sees**
- `place()` converts arena units to pixels from the ring's width at the moment it is called.
- Rotating a phone, or resizing the window, only re-places the fighters in the choice state: `if (state === 'choose') place(3.2, 6.8)`.
- During a fight the next tick re-places them, but after the K.O. there is no further call. The K.O. picture, the crowned winner on "Line 5 is yours", and the "KAI is still standing" screen are left with translateX values computed for the old width. They sit off-centre, overlapping, or clipped by `overflow:hidden`.

**Steps**
1. On a phone, win with A (or lose with B).
2. On the sign, lost or end screen, rotate the phone, or resize the window from 1000px to 360px.

**Proof:** code path.
```
140: $('fA').style.transform = `translateX(${c - half - fw / 2}px)`; ...   // px, from w = $('ring').clientWidth
244: addEventListener('resize', () => { if (state === 'choose') place(3.2, 6.8); });
```
No other call to `place` happens outside a running fight (lines 163, 167, 207, 234).

**Smallest fix:** remember the last placement and redo it on any resize.
```diff
-function place(xa, xb) {
+let lastPlace = [3.2, 6.8];
+function place(xa, xb) {
+  lastPlace = [xa, xb];
   const w = $('ring').clientWidth, ...
...
-addEventListener('resize', () => { if (state === 'choose') place(3.2, 6.8); });
+addEventListener('resize', () => place(...lastPlace));
```

## 4. `build.js` depends on an environment variable the arena reads, so the check fails for no visible reason

File: card/play/build.js:8, 12 (the arena reads `process.env.AOR_SUDDEN`, arena/arena.js:99).

**What the person sees:** this is a developer-facing defect; visitors never see it. A maintainer who has `AOR_SUDDEN=0` in their shell gets different fights.

**Steps**
```
$ AOR_SUDDEN=0 node card/play/build.js --check
NOT TRUE: fights.js is up to date
$ echo $?
1
```
`build.js` calls `fight()` without passing the `suddenDeath` rule, and the rule defaults to `process.env.AOR_SUDDEN !== '0'`. The same ambient variable would change the "later" fight, and the filmed fights would no longer be the ones on the page. I ran only `--check` with the variable set, not the writing mode, because I must not edit files.

**Smallest fix:** pin the rule in `run()`. This assumes `fight()` accepts the rule in its options; I did not confirm it.
```diff
-  const r = fight(bot(champ), bot(chall), { seed, champHp: tiredHp(tired) });
+  const r = fight(bot(champ), bot(chall), { seed, champHp: tiredHp(tired), suddenDeath: true });
```

## Not reported, because I could not show them happening
- Double taps, A/B key presses at the wrong time, and "Back to the choice" during a fight: every path goes through the `state` guard (lines 210, 217, 224, 231, 243), and I found no way around it.
- Re-entering `choose()` while a fight runs: `run++` ends the running loop at its next tick.
- Reduced motion: `calm` and the media query cover the shake, the transitions and the pen animation.
- Screen reader: the headline is a live region and the ring is `aria-hidden`. I found no concrete failure.
