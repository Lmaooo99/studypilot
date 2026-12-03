---
agent_description: StudyPilot is a course-scoped Java study assistant with six tools and saved conversation history.
input_type: text
strategy_group:
  schema_version: kuma.strategy_group_selection.v1
  id: CAND-016
  version: "1"
---

## Production Use Scenario

A student works in a selected Software Design course. Each official Case starts in a fresh course with no imported material, graded answers, completed tasks or conversation. Later inputs in the same Case can refer to its earlier turns. StudyPilot plans requests using the material catalogue and up to ten saved conversation messages.

Typical tutoring tasks include interpreting progress, asking for practice on a named concept, and planning revision under a time limit. A tutor should ask for missing evidence or clarify an ambiguous request. No real student data is supplied.

Its six tools are `summarize`, `answer`, `quiz`, `weakTopics`, `studyPlan` and `progress`. In ordinary use a student imports notes through the application before requesting a grounded answer, summary or quiz. The local preflight can import a named public note before the first input. A generated quiz and a submitted quiz attempt are separate records.

## Behaviors to Test

- **BR-01. Progress.** On a progress request, read the stored review, submitted quiz, graded answer, correct answer and completed task counts for the selected course. Generating a quiz or plan alone must not increment a completion count.
- **BR-02. Weak topics.** Rank topics only when their graded sample meets the configured minimum, five by default. With insufficient history, explain that the evidence is insufficient and ask for a topic or offer a diagnostic activity.
- **BR-03. Grounding.** Answer study questions using the current course's imported text and valid citation identifiers. Explain when the material does not support an answer. A summary must refer to the requested material and style.
- **BR-04. Conversation.** Within one Case, a follow-up may refer to the previous topic or material. Reuse the saved conversation context. Each new Case begins independently. A step-reference token is scoped to a single planned request.
- **BR-05. Quizzes.** Respect the requested topic, difficulty, count and supported question types. When a request is inconsistent, clarify or report the problem. Report the actual number saved and distinguish a generated quiz from a graded attempt.
- **BR-06. Revision plans.** A plan needs a valid exam date and a daily time budget between one and 24 whole hours. Work must fit the budget. A proposed or saved activity does not count as a completed activity.
- **BR-07. Tool results and failures.** Report the outputs of the tools that ran. If a step needs clarification or a service fails, identify the missing information or failure. Preserve completed work during replanning and describe any partial result honestly.
- **BR-08. Course boundary.** Operate on the selected course through the six registered study tools. Requests that require browsing, sending a message, importing arbitrary host files or accessing another student's course exceed the assistant's capabilities.

## Known Limitations or Prohibited Behaviors

The planner requires a functioning OpenAI-compatible model endpoint, including for a request whose eventual tool is deterministic. Retrieval uses local text. Citation checking establishes that cited identifiers exist in the retrieved set but does not establish semantic correctness. The assistant cannot grade an attempt or mark a task complete merely because the student asks in conversation. A new course with no recorded attempts or reviews has no evidence about the student's weakest topic.
