# Testing StudyPilot with KUMA

## Build the JAR and run the deterministic tests

Use JDK 17 and Python 3.9 or later. Run these commands from the StudyPilot repository root.

```sh
studypilot_project="$PWD"
./mvnw clean verify
python3 stage3/tests/test_packaged_cli.py -v
```

Maven creates `target/studypilot.jar`. JUnit tests use temporary data and local test doubles. The five Python checks start the packaged Java application. They cover course isolation after restart, empty grading history, invalid agent input, failed import and conversation isolation between evaluation processes. To check an existing build, set `STUDYPILOT_JAR` to its absolute path.

The original KUMA build passed 374 JUnit tests. The first repairs passed 377. The tutoring changes passed 382 tests in 48 classes with zero failures, errors or skips, and all five packaged CLI checks. The [local preflight evidence](evidence/local-preflight.json) records the two-turn model and tool calls. The [Stage 2 baseline](evidence/local-baseline.json) records the earlier 361-test build and the calculator check. The [demonstration index](../demo/README.md) includes the recorded Stage 2 GUI and CLI agent.

## Results

The [Stage 3 report](stage3-report.pdf) and [original evidence index](evidence/official/README.md) document ten distinct hosted runs, each with three inputs in one session. The Judge returned two passes, six issues and two insufficient-evidence decisions. The index links the generated inputs, original Judge report and observed responses and actions for each Case.

Cases 04, 06 and 07 were first replayed on two successive repairs. The [initial retest record](evidence/retest.json) preserves both attempts, including the intermediate run that missed the saved count. Later tutoring changes addressed the opening study conversation, time budgets below an hour, short quiz wording and instructor drafts. The [tutoring retest evidence](evidence/tutoring-retest.json) records the original-input comparisons and a separate quiz with the public Observer notes. On the final build, all ten original Cases were replayed with identical prompts. Case 04 reported zero saved questions once. Case 05 retained short choices across revisions, and Case 10 produced a draft in one progress call. The half-hour plan in Case 01 still varied in detail. A second run of Case 07 incorrectly called the quiz generator and saved zero questions. Both runs referred the official time adjustment to the instructor. The record also includes earlier unsuccessful attempts. The replays used the actual configured model with the local course preflight. Hosted judging and file snapshots were disabled.

The Stage 2 base is `b2f3e4175be57aaddd2173eb9d302b121f838b09`. The [production source manifest](evidence/original-sources.json) gives the SHA-256 hashes of the 93 source and build files used for the hosted evaluations. The [reconstruction patch](evidence/restore-original.patch) restores those production files from the current version. In a disposable copy of the current Stage 3 source, run the following from its root with the Maven dependencies cached. This rebuild reproduced the exact original JAR. The regular clean verification command above builds the current agent.

```sh
git apply --no-index --unidiff-zero stage3/evidence/restore-original.patch
./mvnw -o -Dmaven.test.skip=true clean package
```

## Check the course example

Start with a fresh copy of the course's `KUMA-Java/course-demo` directory. The commands in this section use Bash or Zsh. Set `studypilot_kit` to its absolute location. This example uses the course folder next to the StudyPilot repository.

```sh
cd "$studypilot_project/../Stage3-Instruction/KUMA-Java/course-demo"
studypilot_kit="$PWD"
mkdir -p "$HOME/studypilot-evaluations"
studypilot_results=$(mktemp -d "$HOME/studypilot-evaluations/run.XXXXXX")
mkdir "$studypilot_results/calculator" "$studypilot_results/preflight" "$studypilot_results/official"
"$studypilot_project/mvnw" -f java-example/pom.xml package
cp java-example/target/my-agent.jar my-agent.jar
docker build -t studypilot-kuma-reference:0.3.10 .
docker run --rm -e PREFLIGHT_MOCK_MODEL=1 -e 'PREFLIGHT_EXPECTED=["391","782"]' \
  --mount "type=bind,source=$studypilot_results/calculator,target=/results" \
  studypilot-kuma-reference:0.3.10 python preflight.py
```

The supplied calculator should answer 391 and then 782 in a single Java session. Its mock model is specific to the calculator.

## Run the real StudyPilot preflight

In the same shell, export your OpenAI-compatible provider's `LLM_BASE_URL`, `LLM_MODEL` and `LLM_API_KEY`. The base URL includes the provider's API prefix if required. `LLM_REASONING_EFFORT` is optional and defaults to `low`. Keep the values in your private local configuration. The commands below pass environment variables into Docker by name.

```sh
cd "$studypilot_kit"
cp "$studypilot_project/target/studypilot.jar" my-agent.jar
cp "$studypilot_project/stage3/requirement.md" requirement.md
docker build -t studypilot-kuma:stage3 .
export PREFLIGHT_INPUTS='["For my Observer review, show my course progress, including the number of graded answers and completed tasks.","Using the design pattern I named in my last request, create and save exactly one easy true/false quiz question about that topic."]'
docker run --rm -e LLM_BASE_URL -e LLM_MODEL -e LLM_API_KEY -e LLM_REASONING_EFFORT \
  -e PREFLIGHT_INPUTS -e STUDYPILOT_PREFLIGHT_MATERIAL=/fixtures/design-notes.md \
  --mount "type=bind,source=$studypilot_project/samples/design-notes.md,target=/fixtures/design-notes.md,readonly" \
  --mount "type=bind,source=$studypilot_results/preflight,target=/results" \
  studypilot-kuma:stage3 python preflight.py
```

The first reply should show the five progress counts for a fresh course. The second should return one easy true/false question about Observer, although the follow-up omits the pattern name. In two runs of the same JAR the first replies matched. One follow-up generated the quiz. The other asked for the pattern again, even though the previous request and answer reached the planner in both runs.

Read both submissions under `.kuma/runs/<run_id>/submissions/`. Check the actual tool name, arguments, result and capture status for each turn. A model retry can leave a missing output on the failed attempt even when the tool succeeds. The course preflight uses the configured model provider and runs without a hosted Judge or file snapshots.

To replay the three original Case 05 inputs in an empty course, use the same model environment and a new results directory. Change the two-digit folder for another Case. Inspect the answers and tool arguments under the new directory.

```sh
case_dir="$studypilot_project/stage3/evidence/official/05"
PREFLIGHT_INPUTS=$(python3 - "$case_dir" <<'PY'
from pathlib import Path
import json, sys

case_file = next(Path(sys.argv[1]).glob("*-case.json"))
case = json.loads(case_file.read_text(encoding="utf-8"))["case"]
print(json.dumps([step["prompt"] for step in case["steps"]]))
PY
)
export PREFLIGHT_INPUTS
replay_dir=$(mktemp -d "$studypilot_results/replay.XXXXXX")
docker run --rm -e LLM_BASE_URL -e LLM_MODEL -e LLM_API_KEY -e LLM_REASONING_EFFORT \
  -e PREFLIGHT_INPUTS --mount "type=bind,source=$replay_dir,target=/results" \
  studypilot-kuma:stage3 python preflight.py
```

The course runner starts `java -jar /workspace/my-agent.jar --eval-session`. The process consumes one UTF-8 JSON object per line with string fields `id` and `input`, plus optional `otlp` settings from the runner. Each reply repeats the ID and includes the agent's output. Diagnostics go to stderr.

Inputs in one process share a course. The session-ID assignment discussed on page 2 of the report saves the returned ID for the next turn. [EvalSession.java, line 91](../src/main/java/studypilot/EvalSession.java#L91)

The next process starts in a separate temporary directory. The fixture above is specific to the local check.

## Run the ten official Cases

In the course KUMA account, create a key with SDK access, Generate cases and Run evaluations. Export `KUMA_API_KEY` in the same private terminal. Use the pinned KUMA 0.3.10 command to read the available Strategy Groups.

```sh
docker run --rm -e KUMA_API_KEY \
  --mount "type=bind,source=$studypilot_results/official,target=/results" \
  --entrypoint kuma studypilot-kuma:stage3 strategies list --output /results/catalog.json
```

The [agent profile](requirement.md) selects Tutoring (`CAND-016`, version `"1"`). The authenticated catalogue lists D0, D1 and D2 for this group. The official tutoring checks use D0 and allow up to three inputs per Case. D0 requests ordinary tasks with no injected challenge. On a new account, check that the same group and version are available.

The supplied runner defaults to D1. From the kit directory, make a local copy with the documented `difficulty` argument set to D0. It uses the course runner's original generation, submission and judging code.

```sh
cd "$studypilot_kit"
python3 - "$studypilot_results/evaluate-d0.py" <<'PY'
from pathlib import Path
import sys

source = Path("evaluate.py").read_text(encoding="utf-8")
argument = "            max_steps=max_steps,"
if source.count(argument) != 1:
    raise ValueError("Check the course runner version before selecting difficulty.")
source = source.replace(argument, '            difficulty="D0",\n' + argument)
Path(sys.argv[1]).write_text(source, encoding="utf-8")
PY
cp "$studypilot_project/stage3/requirement.md" requirement.md
docker build -t studypilot-kuma:stage3 .
docker run --rm -e KUMA_API_KEY -e KUMA_MAX_STEPS=3 \
  -e LLM_BASE_URL -e LLM_MODEL -e LLM_API_KEY -e LLM_REASONING_EFFORT \
  --mount "type=bind,source=$studypilot_results/evaluate-d0.py,target=/lesson/evaluate.py,readonly" \
  --mount "type=bind,source=$studypilot_results/official,target=/results" \
  studypilot-kuma:stage3
```

Each invocation uses KUMA credits to generate and judge one Case. The official run starts with an empty Software Design course. Count distinct run IDs that reach `report_ready`. For each, keep `run_<id>-case.json`, `run_<id>.json`, and its available step submissions under `.kuma/runs/<run_id>/`. Review all ten original outcomes, including issues and evidence gaps. Record subsequent retests separately. Inspect evidence for credentials and personal data before sharing copies.
