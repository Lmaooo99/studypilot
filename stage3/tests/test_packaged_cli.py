"""Integration checks for the packaged CLI. Each invocation starts a new JVM."""
from http.server import BaseHTTPRequestHandler, HTTPServer
import json
import os
from pathlib import Path
import subprocess
import tempfile
from threading import Thread
import unittest


class PackagedCliTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        project = Path(__file__).resolve().parents[2]
        cls.jar = Path(os.environ.get("STUDYPILOT_JAR", project / "target/studypilot.jar")).resolve()
        if not cls.jar.is_file():
            raise FileNotFoundError("Build StudyPilot with ./mvnw clean verify first.")
        java_home = os.environ.get("JAVA_HOME")
        cls.java = str(Path(java_home) / "bin/java") if java_home else "java"

    def setUp(self):
        work = tempfile.TemporaryDirectory()
        self.addCleanup(work.cleanup)
        self.directory = Path(work.name)

    def cli(self, *arguments):
        return subprocess.run(
            [self.java, "-jar", str(self.jar), *arguments],
            cwd=self.directory, capture_output=True, encoding="utf-8", timeout=20,
        )

    def course(self, name):
        result = self.cli("course", "add", name)
        self.assertEqual(0, result.returncode, result.stderr)
        first_line = result.stdout.splitlines()[0]
        self.assertTrue(first_line.startswith("Course ID: "))
        return first_line.removeprefix("Course ID: ")

    def test_import_survives_restart_and_stays_in_selected_course(self):
        design = self.course("Design")
        other = self.course("Other course")
        notes = self.directory / "notes.md"
        notes.write_text("A subject notifies its observers after a state change.\n", encoding="utf-8")
        added = self.cli("material", "import", str(notes), "--course", design)
        self.assertEqual(0, added.returncode, added.stderr)
        self.assertIn("Chunks: 1", added.stdout)
        material_id = added.stdout.splitlines()[0].removeprefix("Material ID: ")
        listed = self.cli("material", "list", "--course", design)
        self.assertEqual(0, listed.returncode, listed.stderr)
        self.assertEqual([material_id, "notes.md"], listed.stdout.split())
        other_list = self.cli("material", "list", "--course", other)
        self.assertEqual(0, other_list.returncode, other_list.stderr)
        self.assertEqual("", other_list.stdout)

    def test_difficulty_with_zero_graded_answers(self):
        course_id = self.course("Design")
        result = self.cli("quiz", "difficulty", "--course", course_id, "--topic", "Observer")
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertIn("Suggested difficulty: MEDIUM", result.stdout)
        self.assertIn("No graded answers", result.stdout)

    def test_missing_agent_request_reports_only_to_stderr(self):
        course_id = self.course("Design")
        result = self.cli("agent", "--json", "--course", course_id)
        self.assertEqual(2, result.returncode)
        self.assertEqual("", result.stdout)
        self.assertIn("study request", result.stderr.lower())

    def test_failed_import_preserves_course_records_on_disk(self):
        selected = self.course("Design")
        self.course("Other course")
        records = self.directory / "data/courses"
        before = {p.name: p.read_bytes() for p in records.glob("*.json")}
        self.assertEqual(2, len(before))
        result = self.cli("material", "import", str(self.directory / "missing.md"), "--course", selected)
        self.assertNotEqual(0, result.returncode)
        self.assertEqual("", result.stdout)
        self.assertTrue(result.stderr.strip())
        after = {p.name: p.read_bytes() for p in records.glob("*.json")}
        self.assertEqual(before, after)

    def test_two_java_evaluation_processes_have_separate_conversations(self):
        prompts = []

        # Offline model test double. The packaged agent still calls its real progress tool.
        class Planner(BaseHTTPRequestHandler):
            def do_POST(self):
                body = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
                prompts.append(body["messages"][-1]["content"])
                plan = {"steps": [{"stepId": "p", "toolName": "progress", "arguments": {}}]}
                reply = {"role": "assistant", "content": json.dumps(plan)}
                data = json.dumps({"choices": [{"message": reply, "finish_reason": "stop"}]}).encode()
                self.send_response(200)
                self.send_header("Content-Type", "application/json")
                self.send_header("Content-Length", str(len(data)))
                self.end_headers()
                self.wfile.write(data)

            def log_message(self, format, *args):
                pass

        server = HTTPServer(("127.0.0.1", 0), Planner)
        thread = Thread(target=server.serve_forever, daemon=True)
        thread.start()
        self.addCleanup(server.server_close)
        self.addCleanup(thread.join, 5)
        self.addCleanup(server.shutdown)
        environment = dict(os.environ)
        environment.pop("STUDYPILOT_PREFLIGHT_MATERIAL", None)
        environment.update(LLM_BASE_URL=f"http://127.0.0.1:{server.server_port}",
                           LLM_MODEL="offline-test-model", LLM_API_KEY="test-only")
        ordinary = self.course("Existing course")
        record = self.directory / "data/courses" / (ordinary + ".json")
        original = record.read_bytes()
        first = "For copper lantern week, show course progress."
        for questions in ([first, "Show it again."], ["Show my progress."]):
            lines = []
            for index, question in enumerate(questions, 1):
                lines.append(json.dumps({"id": str(index), "input": question}))
            result = subprocess.run([self.java, "-jar", str(self.jar), "--eval-session"],
                                    input="\n".join(lines) + "\n", env=environment, cwd=self.directory,
                                    capture_output=True, encoding="utf-8", timeout=30)
            self.assertEqual(0, result.returncode, result.stderr)
            replies = [json.loads(line) for line in result.stdout.splitlines()]
            self.assertEqual([str(i) for i in range(1, len(questions) + 1)], [r["id"] for r in replies])
            for reply in replies:
                self.assertIn("graded answers: 0", reply["output"])
                self.assertFalse(reply["telemetry_export_ok"])
        self.assertEqual(3, len(prompts))
        self.assertIn(first, prompts[1])
        self.assertNotIn(first, prompts[2])
        self.assertEqual(original, record.read_bytes())
        self.assertEqual([], list(self.directory.glob("studypilot-case-*")))


if __name__ == "__main__":
    unittest.main()
