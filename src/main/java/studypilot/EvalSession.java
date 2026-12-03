package studypilot;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.context.Scope;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONParserConfiguration;
import org.json.JSONTokener;

final class EvalSession {
    private final AgentFacade agent;
    private final EvalTrace trace;
    private final String courseId;
    private String sessionId;

    EvalSession(AgentFacade agent, EvalTrace trace, String localMaterial) {
        this.agent = agent;
        this.trace = trace;
        courseId = agent.createCourse("Software Design").getId();
        if (localMaterial != null && !localMaterial.isBlank()) {
            agent.importMaterial(courseId, localMaterial);
        }
    }

    static int start() {
        Path directory = null;
        try (EvalTrace trace = new EvalTrace()) {
            directory = Files.createTempDirectory(Path.of("."), "studypilot-case-");
            AppConfig config = new AppConfig(directory, System.getenv());
            LLMClient model = new OpenAIAdapter(config.getModel(), new EvalModelClient(config, trace), config.getReasoningEffort());
            AgentFacade agent = new AgentFacade(config, model, new EvalToolManager(trace));
            EvalSession session = new EvalSession(agent, trace, System.getenv("STUDYPILOT_PREFLIGHT_MATERIAL"));
            BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
            PrintWriter out = new PrintWriter(System.out, true, StandardCharsets.UTF_8);
            return session.run(in, out, System.err);
        } catch (IOException | IllegalArgumentException | IllegalStateException e) {
            System.err.println("Could not run the evaluation session. Check the working directory and local configuration.");
            return 1;
        } finally {
            if (directory != null) {
                try {
                    removeCase(directory);
                } catch (IOException e) {
                    System.err.println("The temporary evaluation directory could not be removed.");
                }
            }
        }
    }

    int run(BufferedReader in, PrintWriter out, PrintStream errors) throws IOException {
        String line;
        while ((line = in.readLine()) != null) {
            JSONObject request;
            try {
                request = readInput(line);
            } catch (JSONException | IllegalArgumentException e) {
                errors.println("Expected one JSON object with a nonempty string id and input.");
                return 2;
            }
            JSONObject response = answer(request);
            out.println(response);
            out.flush();
            if (out.checkError()) {
                errors.println("The evaluation response pipe closed.");
                return 1;
            }
            if (response.has("error")) {
                errors.println("StudyPilot could not complete the input. See the matching JSON response.");
                return 1;
            }
        }
        return 0;
    }

    private JSONObject answer(JSONObject request) {
        JSONObject response = new JSONObject().put("id", request.getString("id"));
        Span turn = trace.beginInput(request.optJSONObject("otlp"));
        try (Scope scope = turn.makeCurrent()) {
            AgentResult result = agent.runAgent(courseId, sessionId, request.getString("input"));
            sessionId = result.getSessionId();
            response.put("output", result.getFinalAnswer());
            if (result.getStatus() == ResultStatus.FAILED) {
                response.put("error", "agent_execution_failed");
            }
        } catch (RuntimeException e) {
            response.put("error", "agent_execution_failed");
            response.put("output", "StudyPilot could not return an answer for this input.");
        } finally {
            if (response.has("error")) {
                turn.setStatus(StatusCode.ERROR);
            } else {
                turn.setStatus(StatusCode.OK);
            }
            turn.end();
        }
        response.put("telemetry_export_ok", trace.finishInput());
        return response;
    }

    private JSONObject readInput(String line) {
        JSONParserConfiguration strict = new JSONParserConfiguration().withStrictMode();
        JSONTokener tokens = new JSONTokener(line, strict);
        JSONObject input = new JSONObject(tokens, strict);
        if (tokens.nextClean() != 0 || input.getString("id").isBlank() || input.getString("input").isBlank()) {
            throw new IllegalArgumentException("Invalid evaluation input.");
        }
        return input;
    }

    private static void removeCase(Path path) throws IOException {
        if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
            try (DirectoryStream<Path> entries = Files.newDirectoryStream(path)) {
                for (Path entry : entries) {
                    removeCase(entry);
                }
            }
        }
        Files.delete(path);
    }
}
