package studypilot;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class EvalSessionTest {
    private static final String PROGRESS = "{\"steps\":[{\"stepId\":\"p\",\"toolName\":\"progress\",\"arguments\":{}}]}";
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private final MockLLMClient model = new MockLLMClient();
    private final StringWriter output = new StringWriter();
    private final ByteArrayOutputStream errors = new ByteArrayOutputStream();
    private EvalTrace trace;
    private AgentFacade agent;
    private EvalSession session;

    @Before
    public void setUp() {
        trace = new EvalTrace();
        AppConfig config = new AppConfig(folder.getRoot().toPath());
        agent = new AgentFacade(config, model, new EvalToolManager(trace));
        session = new EvalSession(agent, trace, null);
    }

    @After
    public void tearDown() {
        trace.close();
    }

    private String input(String id, String message) {
        return new JSONObject().put("id", id).put("input", message).toString() + "\n";
    }

    private int run(String lines) throws Exception {
        output.getBuffer().setLength(0);
        errors.reset();
        return session.run(new BufferedReader(new StringReader(lines)), new PrintWriter(output),
                new PrintStream(errors, true, StandardCharsets.UTF_8));
    }

    @Test
    public void returnsMatchingIdsAndKeepsTheFirstTurnForTheSecondRequest() throws Exception {
        model.reply(PROGRESS);
        model.reply(PROGRESS);
        String first = "Show progress for my “Observer” review.";
        assertEquals(0, run(input("turn–1", first) + input("turn 2", "Check that again.")));
        String[] lines = output.toString().split("\\R");
        assertEquals(2, lines.length);
        JSONObject firstReply = new JSONObject(lines[0]);
        assertEquals("turn–1", firstReply.getString("id"));
        assertFalse(firstReply.getBoolean("telemetry_export_ok"));
        assertTrue(firstReply.getString("output").contains("graded answers: 0"));
        assertEquals("turn 2", new JSONObject(lines[1]).getString("id"));
        assertTrue(model.getPrompts().get(1).contains(first));
        assertTrue(model.getPrompts().get(1).contains(firstReply.getString("output")));
        assertEquals("", errors.toString());
    }

    @Test
    public void aNewCaseStartsWithAnEmptyCourseAndNoPriorMessages() throws Exception {
        model.reply(PROGRESS);
        model.reply(PROGRESS);
        assertEquals(0, run(input("1", "Show my progress for copper lantern week.")));
        session = new EvalSession(agent, trace, null);
        assertEquals(0, run(input("1", "Show progress.")));
        assertFalse(model.getPrompts().get(1).contains("copper lantern week"));
        assertEquals(2, agent.listCourses().size());
        assertTrue(agent.listCourses().get(1).getMaterials().isEmpty());
    }

    @Test
    public void clarificationIsAnActualAnswerAndTheSessionCanContinue() throws Exception {
        model.reply("{\"steps\":[],\"clarification\":\"Which material should I use?\"}");
        model.reply(PROGRESS);
        assertEquals(0, run(input("a", "Help.") + input("b", "Show progress instead.")));
        String[] lines = output.toString().split("\\R");
        assertEquals(2, lines.length);
        assertTrue(new JSONObject(lines[0]).getString("output").contains("Which material"));
        assertTrue(new JSONObject(lines[1]).getString("output").contains("tasks completed: 0"));
        assertEquals("", errors.toString());
    }

    @Test
    public void aFailedPlannerReturnsItsRealAnswerAndEndsTheCase() throws Exception {
        model.failNext();
        model.failNext();
        assertEquals(1, run(input("first", "Show progress.") + input("unused", "Try again.")));
        String[] lines = output.toString().split("\\R");
        assertEquals(1, lines.length);
        JSONObject response = new JSONObject(lines[0]);
        assertEquals("first", response.getString("id"));
        assertTrue(response.getString("output").contains("Test service failure."));
        assertTrue(errors.toString().contains("could not complete"));
        assertEquals(2, model.getPrompts().size());
    }

    @Test
    public void unreadableCourseReturnsAMatchingErrorBeforeThePlannerRuns() throws Exception {
        String courseId = agent.listCourses().get(0).getId();
        Path file = folder.getRoot().toPath().resolve("data/courses").resolve(courseId + ".json");
        Files.writeString(file, "{");
        assertEquals(1, run(input("lost-course", "Show progress.")));
        JSONObject reply = new JSONObject(output.toString());
        assertEquals("lost-course", reply.getString("id"));
        assertEquals("agent_execution_failed", reply.getString("error"));
        assertFalse(reply.getBoolean("telemetry_export_ok"));
        assertTrue(model.getPrompts().isEmpty());
        assertEquals("{", Files.readString(file));
    }

    @Test
    public void malformedInputEndsOnStderrBeforeCallingTheModel() throws Exception {
        String[] invalid = {"{", "{}", "{\"id\":1,\"input\":\"hello\"}", input("1", "  "),
                "{\"id\":\"1\",\"input\":null}", input(" ", "hello"), "{'id':'1','input':'hello'}",
                "{\"id\":\"1\",\"input\":\"hello\"} trailing"};
        for (String line : invalid) {
            assertEquals(line, 2, run(line));
            assertEquals("", output.toString());
            assertTrue(errors.toString().contains("nonempty string id and input"));
        }
        assertTrue(model.getPrompts().isEmpty());
    }

    @Test
    public void emptyInputEndsCleanlyWithoutInventingATurn() throws Exception {
        assertEquals(0, run(""));
        assertEquals("", output.toString());
        assertEquals("", errors.toString());
        assertTrue(model.getPrompts().isEmpty());
    }

    @Test
    public void evaluationSettingsUseOnlyTheCaseDirectoryAndModelVariables() throws Exception {
        Path directory = folder.newFolder().toPath();
        Files.writeString(directory.resolve(".env"), "LLM_MODEL=ordinary-model\nDATA_DIR=elsewhere\n");
        Map<String, String> environment = new HashMap<>();
        environment.put("LLM_MODEL", "course-test-model");
        environment.put("DATA_DIR", directory.resolve("ordinary-data").toString());
        environment.put("KUMA_API_KEY", "fixture-only");
        AppConfig config = new AppConfig(directory, environment);
        assertEquals(directory.resolve("data"), config.getDataDirectory());
        assertEquals("course-test-model", config.getModel());
        assertEquals("", config.getApiKey());
        assertFalse(Files.exists(directory.resolve("ordinary-data")));
    }

    @Test
    public void localPreflightImportsOnlyTheExplicitFixture() throws Exception {
        Path material = folder.newFile("patterns.md").toPath();
        Files.writeString(material, "The Observer pattern notifies subscribers.");
        session = new EvalSession(agent, trace, material.toString());
        int imports = 0;
        for (Course course : agent.listCourses()) {
            imports += course.getMaterials().size();
        }
        assertEquals(1, imports);
        model.reply(PROGRESS);
        assertEquals(0, run(input("one", "Show progress.")));
        assertTrue(model.getPrompts().get(0).contains("patterns.md"));
    }
}
