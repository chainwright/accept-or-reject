# Fix ambiguous stake line for non-deciding pairs

When the pair does not decide the fight (matters = false) and both win rates are known, the offer line now says "both did about the same in tests". Before, every case except the two clear ones fell back to "both tried 5× on NAME".

### Changes
- `plugin/src/main/kotlin/live/automateai/aor/HabitCopy.kt`: the fallback branch of `stake` now returns "both did about the same in tests".
- The two clear texts are unchanged: "NAME beat both in tests · a tough one" and "both beat NAME in tests".
- `matters = true` and null win rates still return "both tried 5× on NAME".
- The new text is 32 characters, shorter than the longest variant for any name length. That variant is "NAME beat both in tests · a tough one", which is the name plus 34 characters.
- `plugin/src/test/kotlin/live/automateai/aor/HabitCopyTest.kt`: added tests for every branch, including the thresholds 0.2 and 0.8, mixed pairs, a null on one side only, and `matters = true` across many rates. Also added a length check against the longest variant.

### Verification
- Ran `./gradlew test --tests '*HabitCopyTest*' --tests '*ChoiceHabitTest*' --tests '*ResultCardFitTest*'` from `plugin/`. The build succeeded and all three classes passed.

### Notes
- Files changed: the two above, `HabitCopy.kt` and `HabitCopyTest.kt`. Nothing is committed.
- Unsure: `ChoiceHabitTest` renders a hardcoded "both tried 5× on MAX" line, so no existing test draws the new text. I left it alone because you said not to change anything else. The new wording is therefore checked by length only, not by an on-screen render.
- Unsure: the thresholds (below 0.2 is "tough", 0.8 and above is "both beat") were already there. I kept them, so a pair like 0.0 and 0.2 reads as "about the same".
- Unsure: whether "about the same" is plain enough for a visitor reading from 3 metres.
