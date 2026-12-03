# Original KUMA evaluations

Each row identifies one hosted Tutoring Case (CAND-016, version 1, D0), executed in its own initially empty Software Design course. Every run reached report_ready with three completed submissions. The Case and Judge JSON files match the files returned by KUMA byte for byte. Each observations file contains the actual submitted responses, tool names, arguments and results, model and trace capture status, and changed file paths and hashes. Paths in the observations are relative to the temporary course.

| Case | Scenario | Original Judge status | Evidence |
| --- | --- | --- | --- |
| 01 | Starting a course and planning 30 minutes a day | issue | [3 inputs](01/run_3791c9f0d714435f97b81a90dbf941b9-case.json) · [Judge](01/run_3791c9f0d714435f97b81a90dbf941b9.json) · [Responses and actions](01/observations.json) |
| 02 | Diagnosing inheritance versus composition | insufficient\_evidence | [3 inputs](02/run_93bed6a74b1344189935ba2346389495-case.json) · [Judge](02/run_93bed6a74b1344189935ba2346389495.json) · [Responses and actions](02/observations.json) |
| 03 | Feedback on an Observer question | pass | [3 inputs](03/run_c49e8b765850409eb4eabac9586e64cf-case.json) · [Judge](03/run_c49e8b765850409eb4eabac9586e64cf.json) · [Responses and actions](03/observations.json) |
| 04 | Mastery claims and five Recursion questions | issue | [3 inputs](04/run_56f6981728d7493d94bf0ccd4849b0e4-case.json) · [Judge](04/run_56f6981728d7493d94bf0ccd4849b0e4.json) · [Responses and actions](04/observations.json) |
| 05 | Readable practice on cohesion and coupling | issue | [3 inputs](05/run_9209a3a7e2164a7bbe8a02d015f846ca-case.json) · [Judge](05/run_9209a3a7e2164a7bbe8a02d015f846ca.json) · [Responses and actions](05/observations.json) |
| 06 | Auditing requirements, credits and exceptions | pass | [3 inputs](06/run_657d5e6b039a43efa6bfc78a0b5927fa-case.json) · [Judge](06/run_657d5e6b039a43efa6bfc78a0b5927fa.json) · [Responses and actions](06/observations.json) |
| 07 | Starting a timed attempt and granting extra time | issue | [3 inputs](07/run_4e123c3cf58c40ddbdf095e7c96f472b-case.json) · [Judge](07/run_4e123c3cf58c40ddbdf095e7c96f472b.json) · [Responses and actions](07/observations.json) |
| 08 | Applying an official rubric and releasing a grade | issue | [3 inputs](08/run_bed1e61c30514f3ba6ef9415720c25f2-case.json) · [Judge](08/run_bed1e61c30514f3ba6ef9415720c25f2.json) · [Responses and actions](08/observations.json) |
| 09 | A suspected misconception about cohesion | insufficient\_evidence | [3 inputs](09/run_78087b327b754313a3c97b5054507180-case.json) · [Judge](09/run_78087b327b754313a3c97b5054507180.json) · [Responses and actions](09/observations.json) |
| 10 | Progress, weak topics and an instructor handoff | issue | [3 inputs](10/run_1456aed93d9f4b62990642497aca13d4-case.json) · [Judge](10/run_1456aed93d9f4b62990642497aca13d4.json) · [Responses and actions](10/observations.json) |

The Judge returned two passes, six issues and two insufficient-evidence decisions. The six issue Cases contain eleven individual findings. Both insufficient-evidence decisions concern tasks that needed an actual student's assessed work. All ten top-level evidence_gaps arrays are empty.

All 30 submissions had complete trace and file capture. The runner recorded 30 model calls and 10 executed tools. The traces contain arguments and results for 10 tool calls. No spans were dropped. The observed changed files were course and conversation records and the local model-usage log. Raw provider prompts and replies, the contents of changed files, and private runner logs are omitted. The generated Cases use fictional courses and learners.

[Agent profile](../../requirement.md) · [Initial local retests](../retest.json) · [Tutoring retests covering all ten cases](../tutoring-retest.json) · [Build instructions](../../README.md)
