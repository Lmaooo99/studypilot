package studypilot;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

// StudyPilot's JDK HTTP client supplies the actual chat body and reply.
final class EvalModelClient extends OpenAIApiClient {
    private final EvalTrace trace;
    private final String model;

    EvalModelClient(AppConfig config, EvalTrace trace) {
        super(config);
        this.trace = trace;
        model = config.getModel();
    }

    @Override
    public String sendRequest(String body) {
        Span span = trace.startSpan("chat", model, SpanKind.CLIENT);
        try {
            if (span.isRecording()) {
                span.setAttribute("gen_ai.request.model", model);
                span.setAttribute("gen_ai.input.messages", new JSONObject(body).getJSONArray("messages").toString());
            }
            String response = super.sendRequest(body);
            if (span.isRecording()) {
                recordAnswer(span, response);
            }
            return response;
        } catch (RuntimeException e) {
            span.setStatus(StatusCode.ERROR);
            throw e;
        } finally {
            span.end();
        }
    }

    private void recordAnswer(Span span, String response) {
        try {
            JSONObject message = new JSONObject(response).getJSONArray("choices").getJSONObject(0).getJSONObject("message");
            JSONObject answer = new JSONObject().put("role", message.getString("role")).put("content", message.getString("content"));
            span.setAttribute("gen_ai.output.messages", new JSONArray().put(answer).toString());
            span.setStatus(StatusCode.OK);
        } catch (JSONException e) {
            // Leave missing content visible. The normal adapter handles the original response.
            span.setStatus(StatusCode.ERROR);
        }
    }
}
