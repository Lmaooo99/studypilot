# StudyPilot

StudyPilot is the EECS3311 course project for an AI study and learning agent.

## Stage 3 testing and validation

[Stage 3 testing report](stage3/stage3-report.pdf) · [Build and test instructions](stage3/README.md) · [Evidence for all 10 KUMA cases](stage3/evidence/official/README.md)

The report reviews the original hosted evaluations and the local retests after the tutoring fixes.
On Java 17, the final implementation passed 382 JUnit 4 tests in 48 classes and all five packaged CLI checks. [Tested revision 6724777](https://github.com/Lmaooo99/studypilot/commit/6724777fad0d88d535a4b3a867af3b57b59dbd05)

## Stage 2 implementation

[Stage 1 design](Stage1-Report.pdf) · [Stage 2 implementation report](stage2-report.pdf)

Period 1 implements F01-F05: course/material import, summaries, concepts,
questions with checked citation IDs, and flashcard generation/review, plus basic
F11 review tracking. Period 2 adds F06 quiz generation, F07 difficulty
suggestions, F08 saved attempts with objective and model-based grading, F09
weak-topic reports and F10 dated study plans. Failed grades can be retried or
self-assessed against the saved answer and rubric. Period 3 completes F11 progress
recovery and F12: the assistant plans and runs six tools with saved conversation
context, step-result references and bounded retry/replan recovery.
A November 10 native GUI/CLI recording demonstrates all twelve features and the agent.
The student completed a focused guided review of later core paths; this is not an
exhaustive review of every source line. The [native demonstration](https://www.youtube.com/watch?v=eNrlBO0PAuY)
is Unlisted; signed-out playback and twelve feature plus two CLI timestamp links
were verified. The video offers 1080p60 HD.

Updated editable diagrams and PNG exports
are in [docs/uml](docs/uml). The [demonstration index](demo/README.md) describes the
November 10 native recording, feature timestamps and viewing-link status.

## Requirements and build

- JDK 17 or newer
- Internet access for the first Maven Wrapper build
- Python 3.9 or newer for the Stage 3 packaged CLI checks

```sh
./mvnw clean verify
java -jar target/studypilot.jar help
java -jar target/studypilot.jar gui
```

On Windows, use `mvnw.cmd clean verify` for the build. Eclipse can import the
repository as an existing Maven project. Use main class `studypilot.CLI`, program
argument `gui`, and the repository root as the working directory.
Run all commands from the repository root so `.env` and relative data paths resolve
consistently. The wrapper downloads Maven 3.10.0. Project dependencies include
PDFBox 3.0.8, org.json, OpenTelemetry 1.68.0 for evaluation tracing, and JUnit 4.13.2 for tests.

## Local configuration

Copy `.env.example` to `.env` and enter your own OpenAI-compatible API settings.
The base URL must include the provider's API version path. The application will
append `/chat/completions`. Use HTTPS; HTTP is allowed only for local test servers.
The default model is `gpt-6.1-sol`. Availability depends on your provider and account.
Courses, imports, reviews and progress work without an API key.

```sh
cp .env.example .env
```

On Windows, use `copy .env.example .env`. Configuration uses Java Properties syntax:
do not quote values, and use forward slashes in Windows paths, such as `C:/StudyPilot/data`.

Never commit `.env`, credentials, runtime data, or raw AI conversation logs.
The example configuration contains placeholders only.

## Course material commands

```sh
java -jar target/studypilot.jar course add "Software Design"
java -jar target/studypilot.jar course list
java -jar target/studypilot.jar material import samples/design-notes.md --course COURSE_ID
java -jar target/studypilot.jar material list --course COURSE_ID
```

Replace COURSE_ID with the ID printed by course creation. TXT and Markdown imports
keep original line ranges. A chunk's starting line skips leading blank lines and
whitespace to locate its first content. Additional trailing blank lines remain in
its ending range. Long text is split into overlapping chunks while keeping
UTF-16 surrogate pairs together. Files over 20 MiB are rejected. Duplicate files
within a course are skipped with a message, and failed imports do not add materials.

PDF imports extract text separately from each page and retain its original page
number. Scanned PDFs with no extractable text are rejected; OCR is outside the scope.

## AI summaries

```sh
java -jar target/studypilot.jar summarize MATERIAL_ID --course COURSE_ID --style brief
```

The styles are `brief`, `detailed`, and `bullet`. A failed or empty model reply is
retried once. Long materials use batches of 20 chunks and a final merge, up to 20
batches. The saved summary is updated only after the complete operation succeeds.
API requests have a 90-second timeout. Provider errors do not print response bodies
or credentials. Available token counts are saved in `llm-usage.jsonl` under DATA_DIR;
the file contains no prompts, responses, or credentials. Monetary cost is not calculated
by the application; use the provider's billing records for that figure.

`LLM_REASONING_EFFORT` defaults to `low` for the selected model. Leave its value
empty if a different compatible provider does not support that request parameter.

## Concept extraction

```sh
java -jar target/studypilot.jar concepts extract MATERIAL_ID --course COURSE_ID
java -jar target/studypilot.jar concepts list --course COURSE_ID
```

Concepts have names, definitions, optional parent names and source chunk IDs.
The program validates model JSON and source IDs, merges duplicate names, and
removes cyclic or unknown parent links. Invalid responses are retried once.
An empty result preserves earlier concepts. Up to 400 chunks are processed in
batches of 20. An absent or null parent means no parent. A source ID outside the
supplied batch causes one retry; if any batch still fails, no concepts from that
extraction are saved. Cycle cleanup removes a link on the cycle while preserving
legal links leading into it.

## Questions with citations

```sh
java -jar target/studypilot.jar ask "What does the Observer pattern do?" --course COURSE_ID
```

`RETRIEVAL_MODE=tfidf` selects TF-IDF cosine scoring; `keyword` selects keyword
matching. Both return at most five matching chunks. Common English words such as
"the", "what" and "can" are ignored when matching. No model call is made when
retrieval finds no matching chunks. Unknown citation IDs are removed; a reply with
no valid citation is retried once, and if the second reply still has none, the
answer is shown with an "Uncited:" label and no sources. Ambiguous questions can
return a clearly labeled clarification request.

Citation checking establishes that a chunk was retrieved. It does not prove that
every sentence of the answer is supported. Retrieval is lexical and does not use
an embedding model. The Stage 3 Cases with missing material showed how the agent
handles missing evidence. They did not establish the accuracy of answers against source passages.

## Implementation approach

Plain Java and Swing follow the Stage 1 design. JSON repositories use explicit
field mapping. PDFBox handles PDF text extraction. Tests use JUnit 4.
The implemented patterns are Facade, Strategy, Adapter, Factory Method and Observer.

To follow the code, start with a single operation such as importing a material:

1. `CLI.materialCommand` or `SwingGUI.StudyWorker` receives the input.
2. `AgentFacade` calls `CourseService`, which checks the file and creates chunks.
3. `CourseRepository` converts each object to JSON and saves the course.

The other features follow the same route through the facade and their service.
Model calls use `OpenAIAdapter`; model output is checked by `ResponseParser` and
the relevant service before it is saved. SwingWorker keeps slow file and model
operations from blocking the GUI.

## Development records

See [the development log](docs/development-log.md) for project decisions and checks,
and [the task board](docs/stage2-tasks.md) for the remaining work.

## Flashcards and review

```sh
java -jar target/studypilot.jar flashcards generate MATERIAL_ID --course COURSE_ID --count 5
java -jar target/studypilot.jar review COURSE_ID
java -jar target/studypilot.jar flashcards show CARD_ID --course COURSE_ID
java -jar target/studypilot.jar review COURSE_ID --card CARD_ID --remembered true
java -jar target/studypilot.jar progress --course COURSE_ID
java -jar target/studypilot.jar history --course COURSE_ID
```

Replace MATERIAL_ID and CARD_ID with IDs printed by the application. Generation
accepts 1-50 cards and materials with up to 400 chunks. Cards with an empty front or
back are skipped and the other cards are kept; a reply with no valid card is retried
once. Duplicate fronts are removed and the actual number of new cards is reported.
The GUI has a Flip card button;
Remembered and Not yet save the review. The CLI shows the back with `flashcards show`
and records a review with `review --card ... --remembered true|false`.

Never-reviewed cards come first, followed by low-mastery cards. Mastery is the
remembered count divided by the review count. Review statistics do not rank weak
quiz topics. ProgressTracker notifies HistoryRecorder and the GUI's DashboardView.
Review counts, card mastery, and history are restored after restarting the app.

## Quiz generation

```sh
java -jar target/studypilot.jar quiz create --course COURSE_ID --topic "Observer" --count 3 --difficulty medium --types multiple-choice,true-false,short-answer
java -jar target/studypilot.jar quiz list --course COURSE_ID
java -jar target/studypilot.jar quiz show QUIZ_ID --course COURSE_ID
```

The Quizzes tab offers the same topic, count, difficulty and type choices, plus a
saved-quiz selector. Suggested is the default difficulty choice; a specific level
overrides it. Request 1-50 questions and at least one per selected type. Counts are balanced
across the selected types. QuizService retrieves up to five relevant chunks and
sends them to the model. No matching material means no model call.

QuestionCreator.buildQuestion checks common fields and calls the factory method
implemented by MCQQuestionCreator, TrueFalseQuestionCreator or
ShortAnswerQuestionCreator. Multiple-choice options must be distinct and contain
the correct answer. True/false answers must be unambiguous, and short answers need
a model answer and a rubric. Malformed and repeated questions are discarded.
The service keeps valid questions and makes at most two additional requests to
replace missing ones. It reports the actual count, which may be smaller than requested.

Quizzes are saved under `quizzes/QUIZ_ID.json`. Saved content cannot be overwritten;
a newly generated quiz gets a new ID. Reading it after restart preserves the
original question IDs, types, answers and rubrics. The displayed questions omit
the answer key.

## Suggested difficulty

```sh
java -jar target/studypilot.jar quiz difficulty --course COURSE_ID --topic "Observer"
```

The suggestion compares two graded samples: answers from saved quizzes with the
requested topic, and answers with the matching question concept in progress statistics.
It uses the larger sample and prefers the quiz-topic sample on a tie. An unattempted
or sparsely graded matching quiz cannot hide a larger concept sample. Existing quizzes
work without migration. Question concepts remain
separate for weak-topic reports; they are not overwritten with the quiz topic.
Names ignore case and outer spaces, and courses are kept separate. PENDING answers and flashcard reviews do
not contribute. Accuracy is fully correct answers divided by graded answers. With
fewer than five graded answers, the level is Medium. Otherwise accuracy below 50%
gives Easy, accuracy at or above 80% gives Hard, and the rest gives Medium. The output explains the level and sample count; with no results it says so.

The query needs no API key and makes no model call. Healthy saved files remain
unchanged; opening the course may repair derived progress/history caches. The GUI's
Show suggestion button shows the same level and reason. Quiz creation uses the
suggestion unless a level is selected in the GUI or supplied with `--difficulty` in
the CLI. An invalid CLI difficulty value prints a warning and uses the suggestion.

## Quiz attempts and grading

```sh
java -jar target/studypilot.jar quiz take QUIZ_ID --course COURSE_ID
java -jar target/studypilot.jar quiz submit ATTEMPT_ID --course COURSE_ID --answers data/answers.json
java -jar target/studypilot.jar quiz attempt ATTEMPT_ID --course COURSE_ID
java -jar target/studypilot.jar quiz attempts --course COURSE_ID
```

`quiz take` creates a new attempt every time and prints the question IDs. Put those
IDs in an answers file, replacing the placeholders below:

```json
{"answers":{"QUESTION_ID_1":"1","QUESTION_ID_2":"true","QUESTION_ID_3":"My short answer"}}
```

Use the displayed 1-based option number for multiple choice and `true` or `false`
for true/false. Any other objective answer, such as `B` or `yes`, is rejected and
nothing is saved, so the attempt can be corrected and submitted again. Omitted or
blank answers score zero. Objective grading reads the
saved answer key and needs no API key. Each nonempty short answer makes one model
call using the saved question, model answer and rubric. A grade is accepted only
when it contains an integer within the question's point range and a nonempty
explanation. A service failure or invalid reply leaves that answer PENDING.

The Quizzes tab has Start attempt, an answer table, Submit answers and a saved
attempt selector. Submitted answers cannot be edited; start a new attempt to retake
the quiz. Repeating a submission returns its original answers, time and results.
It does not grade again or add duplicate progress/history entries.

Scores use only graded points and show the pending count separately. An attempt
with no graded answers shows an unavailable score. Progress counts submitted
attempts, but PENDING results do not enter graded-answer or topic statistics.
Attempt and result IDs preserve these counts after restarting. Attempts are stored
under `attempts/ATTEMPT_ID.json`; the original quiz is never changed by grading.

To resolve pending short answers:

```sh
java -jar target/studypilot.jar quiz regrade ATTEMPT_ID --course COURSE_ID
java -jar target/studypilot.jar quiz model-answer ATTEMPT_ID QUESTION_ID --course COURSE_ID
java -jar target/studypilot.jar quiz selfgrade ATTEMPT_ID QUESTION_ID right --course COURSE_ID
```

`quiz attempt` prints pending question IDs. `regrade` calls the model once for each
pending answer and leaves earlier grades unchanged. With no pending answers, it
reports that there is nothing to grade and makes no model call. `model-answer`
shows the saved model answer, rubric and your answer. Compare them, then use
`selfgrade` with `right` for full points or `wrong` for zero. Self-assessment needs
no API key and is labeled in the explanation. An already graded answer cannot be
self-graded again.

The GUI offers Retry pending grading and Self-grade selected answer. Select a
pending short-answer row to read the comparison and choose Correct, Incorrect or
Cancel. Newly resolved results update progress once; the original answers and
submission time stay unchanged. The Stage 3 Cases lacked the individual submissions
needed to evaluate the accuracy of model-assigned scores.

Partial points contribute to the quiz score. Topic accuracy counts fully correct
GRADED answers, so partial credit does not count as a fully correct answer for
difficulty or weak-topic statistics. Resolving a pending answer changes later
suggestions and plan context; an earlier saved study plan retains its content.

## Weak-topic reports

```sh
java -jar target/studypilot.jar weak-topics --course COURSE_ID
```

The Progress tab's Weak topics button runs the same report. Topics are ranked by
fully correct answers divided by graded answers, lowest accuracy first; tied names
are ordered alphabetically. PENDING answers and flashcard mastery do not count.
Topics with too few stored graded results appear under Insufficient data. With no
eligible topics, the report says there is not enough data and makes no model call.

`WEAK_TOPIC_MIN_RESULTS` defaults to 5 in local configuration and must be a positive
integer. This setting controls weak-topic reports; difficulty suggestions still
require five graded answers. Topic names come from stored quiz results, so a topic
with no graded results cannot be ranked.

For an eligible ranking, the model makes one brief explanation from the computed
counts. If the reply fails or is empty, the ranking stays visible and the report
says the AI explanation is unavailable. The report is not saved and does not change study records;
a real model call may append its token counts to the existing usage log. The Java
code fixes the numbers and order. The Stage 3 Cases tested the response to
insufficient grading history. The quality of advice for a topic with enough graded
answers remains unmeasured.

## Study plans

```sh
java -jar target/studypilot.jar plan --course COURSE_ID --exam YYYY-MM-DD --hours 2
java -jar target/studypilot.jar plan list --course COURSE_ID
java -jar target/studypilot.jar plan show PLAN_ID --course COURSE_ID
java -jar target/studypilot.jar plan complete PLAN_ID TASK_ID --course COURSE_ID
```

Replace the date with today or a later exam date. Import course material first.
Hours per day must be a whole number from 1 to 24. The Study plans tab has the same
date/hour inputs, saved plans and tasks. To record a completed task, select it,
tick Completed selected task and choose Save completion.

The model proposes reading, card review and quiz activities. Java checks the task
fields, dates and total minutes for each day before saving. Generation makes at
most three proposal attempts, using any validation errors to request a correction.
If every proposal fails, no plan is saved. A proposal that exceeds the daily budget
is asked to reduce task lengths or scope; the saved plan shows a notice when this
happens.

The prompt uses measured graded-topic counts and up to the first eight material
chunks. It does not call the weak-topic explanation service. Without enough graded
history, the first task must be a diagnostic quiz today, and the plan identifies
this limitation. Study tasks are a schedule: completing an activity and marking it
done are student actions. Generating a plan does not execute its quizzes or reviews.
Use the Flashcards and Quizzes features to prepare any activities you need.

Saved plan/task IDs and completion states survive restart. Completing the same task
again does not add another count or history event. If progress or history cannot be
saved after the task's done flag, repeat the completion to finish recording it.
Plans from another course and task IDs outside the selected plan are rejected.
Task descriptions still need review; fitting the time budget does not prove that
the schedule covers the whole course.

## Study assistant

```sh
java -jar target/studypilot.jar agent "Show progress, then summarize design-notes.md briefly" --course COURSE_ID --json
java -jar target/studypilot.jar agent "Summarize the same material in bullet style" --course COURSE_ID --session SESSION_ID --json
```

Enter the request before the options. `--json`, `--course` and `--session` cannot
replace the request; those inputs are rejected before planning.

Use an imported file name in the first request. A new request without --session
creates a UUID session. Reuse the returned sessionId for a follow-up, including
after restarting. A saved session belongs to one course and cannot be reused for
another course. The Assistant tab has a request box, session field and New chat
button. It shows new messages in the current window, with the execution trace in
the results area.

The planner receives course/material names and IDs, available tool descriptions
and the last ten saved messages. It chooses among summarize, answer, quiz,
weakTopics, studyPlan and progress. These tools call the same services as the
other GUI/CLI features. Each plan contains at most eight steps. The application
rejects unknown tools, repeated step IDs, missing/extra arguments and attempts to
change the selected course through tool arguments.

For short practice questions, ask the assistant to use short wording and choices.
If the course has no material, the brief format reports how many questions were
saved and offers a short exercise you can try while collecting your notes.
To prepare a progress update for an instructor, ask for a draft. It shows the
current course counts and the topics with enough graded answers to rank. You
choose whether to share it.

The result includes the session ID, status, final answer, plan, actual tool results
and trace. The final answer uses the tool outputs. A tool with insufficient data
asks for clarification; for example, no graded history cannot establish a weakest
topic. A failed step is retried or replanned within the limits below, keeping earlier results. JSON output is
one object on stdout, except invalid command input, which prints its message on
stderr with exit code 2. Application failures return 1. A clarification is a normal
response with exit code 0.

A whole argument can reference a named data field from an earlier successful step,
for example `"topic":"$step1.topic"`. Forward, self and cyclic dependencies are
rejected. References belong to the current request; a later conversation request
uses saved context and literal IDs instead. Missing result fields cause replanning
before the dependent tool runs. Embedded references to known step IDs are rejected;
ordinary text such as `this.$store.state` is allowed. Literal counts, types, dates, hours and styles are
validated; resolved values are checked again before dispatch.

Each failed tool action receives at most two extra agent retries. Input errors
replan without a tool retry, and insufficient data asks for clarification. Each
request permits at most two replans, with at most eight steps in each plan.
Successful IDs cannot change their tool or resolved arguments. During replanning,
an action with the same tool name and normalized resolved arguments reuses its earlier
result, including under another ID. An exhausted identical failure keeps its spent
retry budget. Explicit repeated steps within the original plan still run separately.
A new request starts fresh budgets, even when it uses the same saved session.
Normalization trims outer spaces, standardizes integers and quiz type/difficulty
names, and fills the fixed quiz count/types and summary style defaults. Type order
is preserved because it affects how question counts are distributed. An omitted
history-based difficulty is distinct from an explicit level. Other wording changes
are distinct actions; the controller does not infer semantic equivalence.

The trace lists every planned step, including steps that are rejected or never run,
and records reference resolution, calls, retries, replans, reuse and stopping.
JSON plan/results list encountered step IDs across plans; the combined list can be
longer than eight. A repaired failed ID shows its latest result; earlier errors
remain in the trace. Plan entries include retriesUsed; result retryable describes
the failure type, while the controller still enforces the request's limits.
Existing services keep their own bounded generation retries. An unusable planner
reply is retried once. Conversation files preserve both the original request and
final reply together in one JSON replacement. A memory-save failure retains completed
tool results and the previously saved conversation, without adding a half turn.
The overall status is FAILED and the CLI returns 1 even when earlier tools succeeded.
Inspect those tool results before retrying; rerunning the request can repeat their effects.
With --json, an unreadable saved conversation also produces a FAILED JSON object;
its session ID is empty if no session could be established.
Failed planning turns are saved as failures when conversation storage is writable.
Invalid saved message fields or unreadable conversation JSON stop the request
before planning and leave the original file unchanged. The ten-message planning
window does not remove earlier turns from the saved conversation.

## Storage and verification

Runtime files are under DATA_DIR, which defaults to the ignored `data` folder.
Courses use `courses/COURSE_ID.json`; plans use `plans/PLAN_ID.json`; assistant
messages use `conversations/SESSION_ID.json`. Progress and
history use `progress.json` and `history.json`. Unreadable regular progress/history
files are moved to unique `.bak-*` files before starting empty, with a warning.
When a course is opened, ProgressRestorer checks its saved cards, submitted attempts
and completed tasks and rebuilds missing or inconsistent derived counts. Only
GRADED answers enter accuracy, difficulty or weak-topic statistics. Healthy reads
and repeated task completion leave the saved files unchanged.

A flashcard's count and its review event are saved together in the course file.
Submitted attempts and completed tasks are also saved before derived progress/history.
A primary source-save failure is reported as an error. If only a derived save fails,
the action is already saved: the application warns, keeps current source-backed
counts/events in memory and retries the cache write on a later course read. It also
retries when an older cache file still exists. Do not repeat the review to repair a cache.
Pending in-memory writes are retried even when an older counted source is unreadable.
After a restart, unavailable source records can still prevent rebuilding newer counts
until those source records are repaired; CLI commands run in separate processes.
Stable event and attempt/question IDs prevent duplicate counts and history.

The dashboard reads memory snapshots without starting recovery or writing files.
Small synchronized methods protect progress/history snapshots and skipped-file warning
lists during the existing Swing worker and event-thread interaction. Storage notices describe issues encountered during the
current run and remain visible after a later repair.

Older course files retain review counts even without detailed review events.
Recovery cannot reconstruct unavailable history: missing quiz entries are labelled
as current attempt snapshots using the original submission time. New completed tasks
save completedAt and restore that actual time; legacy tasks without a completion time
keep it unknown and use an explicitly labelled recovery time in history. Repeated
completion preserves the original timestamp. History is returned in time order.
Course, quiz, attempt and plan lists skip a saved file that cannot be read, such
as a damaged file or a Finder copy, and name it in a storage warning; the file is
not changed. When a skipped or missing record was already counted, the existing
counts are kept with a warning; those source files need repair. Directories at the
progress/history paths are preserved and reported in warnings; readable study records
remain usable while those derived paths are blocked.

Saved source locations, question points and grading scores must be JSON integers.
Saved grading flags must be JSON booleans. Course loading
checks distinct material/chunk IDs, matching source file names and consistent page
or line references. Opening invalid course or quiz data reports an error and leaves
the original file intact; it never truncates decimals or changes IDs to repair it.

Individual JSON saves use temporary-file replacement. Separate files are not one
transaction. Use one writable application instance per data directory.

```sh
./mvnw clean verify
python3 stage3/tests/test_packaged_cli.py -v
```

The JUnit tests use temporary directories, a test-only MockLLMClient and a local
HTTP server for adapter tests. The five CLI checks start the packaged JAR. Both
suites run without a paid API key. Test doubles are excluded from the application
JAR. Live checks of summaries, concepts, cited
answers, cards, quizzes, grading, weak-topic explanations and plans are recorded
separately in the development log.

## Stage 2 tracking

- [Task board](docs/stage2-tasks.md)
- [Period 1 code commits](docs/period-1-commits.md)
- [Period 2 code commits](docs/period-2-commits.md)
- [Period 3 code commits](docs/period-3-commits.md)
- [Implementation working record](docs/implementation-working-record.md)
- [Usage checkpoint](docs/usage-checkpoint.json)

The working record supplies the feature, design-change and collaboration details
used in the Stage 2 report. Section 5 of that report gives token counts for the
recorded sessions and estimates their API-equivalent costs.
