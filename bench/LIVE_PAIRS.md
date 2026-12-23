# Live pairs: what the logs say

Between visitors the right pane shows Junie's session for the next pair as it happens: the scouting of the champion, the two Junie runs, the moment each run writes `bot_A.js` and `bot_B.js`, the five test fights, the two changed lines themselves (without saying which is A, so the pane never gives the winner away), and, in one grey line, how many drafts were not used. The first run whose pair passes the checks is taken and the other is stopped.

## Effort

Junie gets low reasoning effort both as a flag and as `JUNIE_EFFORT` in its environment: with the flag alone most runs sat on one model request until the limit (a small bench on 19 December, [bench/effort_2026-12-19.txt](effort_2026-12-19.txt): 0 of 4 preparations ended inside 45 seconds with the flag alone, 3 of 4 with the variable added, those three in 18 to 20 seconds, 2 of them live). A run that sits quiet on one request for 16 seconds with its pair unwritten is started again once (runs that did write a pair went quiet for at most 13.9 seconds in 93 sessions on 19 December: [bench/junie_quiet.py](junie_quiet.py), output in [bench/junie_quiet_2026-12-19.txt](junie_quiet_2026-12-19.txt)).

## Three IDE runs, nine pairs each

Three IDE runs on 19 December with both changes, 9 pairs each: in the first, 7 of 9 pairs were live (17 to 45 seconds) and twice no usable live pair came within the 45-second limit ([lane log](lane_fix_run8_2026-12-19.txt)); in the second (build 7388deb), 6 of 9 were live (15 to 41 seconds) and a cached pair was used three times: once Junie hit the 45-second limit, once both runs repeated the last pair, and once one run's pick did not change the outcome and the other run's two changes did the same thing ([lane log](lane_r10b_2026-12-19.txt)); in the third (build 9d5546c), 5 of 9 were live (14 to 23 seconds) and a cached pair was used four times: three times no usable live pair came within the 45-second limit (files missing, or picks that changed nothing), and once both runs wrote a line that barely fired ([lane log](lane_r10c_2026-12-19.txt)). Every cached pair is labelled CACHED on screen.

## Token and live line

The token reaches Junie as `JUNIE_API_KEY` in its environment, never on its command line. While Junie writes, during the result screen and the replay, the strip at the bottom of the booth shows the line Junie just wrote ("bot_B.js: me.near && me.hp < 21 ? 'retreat' :") the moment each file exists. Junie's CLI reports finished steps rather than tokens, so this is the file as written, not a typing animation.
