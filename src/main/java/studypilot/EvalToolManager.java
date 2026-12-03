package studypilot;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.context.Scope;
import java.util.Map;
import org.json.JSONObject;

final class EvalToolManager extends ToolManager {
    private final EvalTrace trace;

    EvalToolManager(EvalTrace trace) {
        this.trace = trace;
    }

    @Override
    ToolResult callTool(Tool tool, Map<String, String> arguments) {
        Span span = trace.startSpan("execute_tool", tool.getName(), SpanKind.INTERNAL);
        if (!span.isRecording()) {
            return tool.execute(arguments);
        }
        try (Scope scope = span.makeCurrent()) {
            span.setAttribute("gen_ai.tool.name", tool.getName());
            span.setAttribute("gen_ai.tool.call.arguments", new JSONObject(arguments).toString());
            ToolResult result = tool.execute(arguments);
            JSONObject observed = new JSONObject().put("status", result.getStatus().name())
                    .put("output", result.getOutput()).put("message", result.getErrorMessage())
                    .put("data", new JSONObject(result.getData()));
            span.setAttribute("gen_ai.tool.call.result", observed.toString());
            if (result.getStatus() == ResultStatus.FAILED) {
                span.setStatus(StatusCode.ERROR);
            } else {
                span.setStatus(StatusCode.OK);
            }
            return result;
        } catch (RuntimeException e) {
            span.setAttribute("gen_ai.tool.call.result", new JSONObject().put("exception", e.getClass().getSimpleName()).toString());
            span.setStatus(StatusCode.ERROR);
            throw e;
        } finally {
            span.end();
        }
    }
}
