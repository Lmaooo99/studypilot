package studypilot;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class EvalTraceTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private HttpServer server;
    private String url;
    private EvalTrace trace;
    private EvalSession session;
    private int receiverStatus = 200;
    private int exports;
    private String receivedSpans = "";
    private String receivedHeader = "";

    @Before
    public void setUp() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/traces", new HttpHandler() {
            public void handle(HttpExchange call) throws IOException {
                exports++;
                receivedSpans = new String(call.getRequestBody().readAllBytes(), StandardCharsets.ISO_8859_1);
                receivedHeader = call.getRequestHeaders().getFirst("Authorization");
                call.getResponseHeaders().add("Content-Type", "application/x-protobuf");
                call.sendResponseHeaders(receiverStatus, -1);
                call.close();
            }
        });
        server.createContext("/chat/completions", new HttpHandler() {
            public void handle(HttpExchange call) throws IOException {
                call.getRequestBody().readAllBytes();
                String plan = "{\"steps\":[{\"stepId\":\"p\",\"toolName\":\"progress\",\"arguments\":{}}]}";
                JSONObject message = new JSONObject().put("role", "assistant").put("content", plan)
                        .put("reasoning_content", "fixture-internal-content");
                JSONObject choice = new JSONObject().put("message", message).put("finish_reason", "stop");
                byte[] body = new JSONObject().put("choices", new JSONArray().put(choice)).toString().getBytes(StandardCharsets.UTF_8);
                call.sendResponseHeaders(200, body.length);
                call.getResponseBody().write(body);
                call.close();
            }
        });
        server.start();
        url = "http://127.0.0.1:" + server.getAddress().getPort();
        Map<String, String> settings = new HashMap<>();
        settings.put("LLM_BASE_URL", url);
        settings.put("LLM_API_KEY", "local-model-test-credential");
        settings.put("LLM_MODEL", "local-test-model");
        AppConfig config = new AppConfig(folder.getRoot().toPath(), settings);
        trace = new EvalTrace();
        LLMClient model = new OpenAIAdapter(config.getModel(), new EvalModelClient(config, trace));
        session = new EvalSession(new AgentFacade(config, model, new EvalToolManager(trace)), trace, null);
    }

    @After
    public void tearDown() {
        trace.close();
        server.stop(0);
    }

    private JSONObject settings(String endpoint) {
        return new JSONObject().put("OTEL_EXPORTER_OTLP_TRACES_ENDPOINT", endpoint)
                .put("OTEL_EXPORTER_OTLP_TRACES_PROTOCOL", "http/protobuf")
                .put("OTEL_EXPORTER_OTLP_TRACES_HEADERS", "Authorization=Bearer local-receiver-fixture");
    }

    private JSONObject ask(String id, JSONObject otlp) throws Exception {
        JSONObject request = new JSONObject().put("id", id).put("input", "Show progress for my test course.").put("otlp", otlp);
        StringWriter response = new StringWriter();
        int code = session.run(new BufferedReader(new StringReader(request.toString())), new PrintWriter(response),
                new PrintStream(new ByteArrayOutputStream()));
        assertEquals(0, code);
        return new JSONObject(response.toString());
    }

    @Test
    public void acknowledgesDeliveredModelAndToolEvidenceWithoutIncludingCredentials() throws Exception {
        JSONObject reply = ask("first", settings(url + "/v1/traces"));
        assertTrue(reply.getBoolean("telemetry_export_ok"));
        assertEquals("Bearer local-receiver-fixture", receivedHeader);
        assertTrue(receivedSpans.contains("gen_ai.input.messages"));
        assertTrue(receivedSpans.contains("gen_ai.output.messages"));
        assertTrue(receivedSpans.contains("execute_tool progress"));
        assertTrue(receivedSpans.contains("gen_ai.tool.call.arguments"));
        assertTrue(receivedSpans.contains("tasks completed: 0"));
        assertFalse(receivedSpans.contains("local-model-test-credential"));
        assertFalse(receivedSpans.contains("local-receiver-fixture"));
        assertFalse(receivedSpans.contains("fixture-internal-content"));
    }

    @Test
    public void aRejectedExportLeavesTheRealAnswerAvailable() throws Exception {
        receiverStatus = 403;
        JSONObject reply = ask("id", settings(url + "/v1/traces"));
        assertFalse(reply.getBoolean("telemetry_export_ok"));
        assertTrue(reply.getString("output").contains("graded answers: 0"));
        assertEquals(1, exports);
    }

    @Test
    public void theNextInputNeverReusesThePreviousReceiverSettings() throws Exception {
        assertTrue(ask("one", settings(url + "/v1/traces")).getBoolean("telemetry_export_ok"));
        assertFalse(ask("two", new JSONObject()).getBoolean("telemetry_export_ok"));
        assertEquals(1, exports);
    }

    @Test
    public void anUnrecognizedReceiverPathGetsNoExport() throws Exception {
        JSONObject reply = ask("a", settings(url + "/other"));
        assertFalse(reply.getBoolean("telemetry_export_ok"));
        assertTrue(reply.getString("output").contains("Reviews completed: 0"));
        assertEquals(0, exports);
    }
}
