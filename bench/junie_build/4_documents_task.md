This repo is Accept or Reject, a booth game that runs inside IntelliJ IDEA: a Kotlin plugin in plugin/, a fight engine and the pair maker in arena/ (plain Node), a static phone card in card/, logs in bench/.

README.md, JUDGES.md and AI_SHOWCASE.md make many statements about what the code does and what we measured. Check them. Take every statement that can be true or false (a number, a key, a file, "always", "never", "only", what the screen shows, what happens when something fails) and compare it with the code or the log it is about. Open the code and the logs; do not trust one document because another one says the same.

Do not edit any file in the repo. You may write throwaway scripts in /tmp/junie-review4 (node is available; do not start an IDE, do not call junie).

Write your answer to /tmp/junie-review4/FINDINGS.md: at most 10 findings, the most misleading first. For each: file and line of the statement, the statement quoted, what the code or log really says with file and line quoted, and a replacement sentence as short as the original. Then one list of the statements you checked and found true. Leave out style and wording you would only like better. Fewer findings with proof are better than ten guesses.
