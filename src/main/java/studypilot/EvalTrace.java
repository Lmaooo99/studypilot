package studypilot;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Context;
import io.opentelemetry.exporter.otlp.http.trace.OtlpHttpSpanExporter;
import io.opentelemetry.sdk.trace.ReadWriteSpan;
import io.opentelemetry.sdk.trace.ReadableSpan;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.SpanProcessor;
import io.opentelemetry.sdk.trace.data.SpanData;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;

// The runner gives each input a different local receiver token. Export only its own spans.
final class EvalTrace implements AutoCloseable {
    private final CompletedSpans completed = new CompletedSpans();
    private final SdkTracerProvider provider = SdkTracerProvider.builder().addSpanProcessor(completed).build();
    private final Tracer tracer = provider.get("studypilot.evaluation");
    private OtlpHttpSpanExporter exporter;

    Span beginInput(JSONObject settings) {
        completed.spans.clear();
        if (settings != null) {
            try {
                exporter = openReceiver(settings);
            } catch (RuntimeException e) {
                exporter = null;
            }
        }
        return startSpan("invoke_agent", "StudyPilot", SpanKind.INTERNAL);
    }

    private OtlpHttpSpanExporter openReceiver(JSONObject settings) {
        URI endpoint = URI.create(settings.getString("OTEL_EXPORTER_OTLP_TRACES_ENDPOINT"));
        String protocol = settings.getString("OTEL_EXPORTER_OTLP_TRACES_PROTOCOL");
        String header = settings.getString("OTEL_EXPORTER_OTLP_TRACES_HEADERS");
        if (!"http".equals(endpoint.getScheme()) || !"127.0.0.1".equals(endpoint.getHost())
                || endpoint.getPort() < 1 || endpoint.getPort() > 65535 || !"/v1/traces".equals(endpoint.getRawPath())
                || endpoint.getRawUserInfo() != null || endpoint.getRawQuery() != null || endpoint.getRawFragment() != null
                || !"http/protobuf".equals(protocol) || !header.matches("Authorization=Bearer [A-Za-z0-9._~+/=-]+")) {
            return null;
        }
        return OtlpHttpSpanExporter.builder().setEndpoint(endpoint.toString())
                .addHeader("Authorization", header.substring("Authorization=".length()))
                .setTimeout(Duration.ofSeconds(3)).build();
    }

    Span startSpan(String operation, String name, SpanKind kind) {
        if (exporter == null) {
            return Span.getInvalid();
        }
        Span span = tracer.spanBuilder(operation + " " + name).setSpanKind(kind).startSpan();
        span.setAttribute("gen_ai.operation.name", operation);
        return span;
    }

    boolean finishInput() {
        if (exporter == null) {
            return false;
        }
        try {
            return !completed.spans.isEmpty()
                    && exporter.export(completed.spans).join(4, TimeUnit.SECONDS).isSuccess();
        } catch (RuntimeException e) {
            return false;
        } finally {
            exporter.close();
            exporter = null;
        }
    }

    @Override
    public void close() {
        if (exporter != null) {
            exporter.close();
        }
        provider.close();
    }

    private static class CompletedSpans implements SpanProcessor {
        private final List<SpanData> spans = new ArrayList<>();

        public boolean isStartRequired() {
            return false;
        }

        public void onStart(Context parent, ReadWriteSpan span) {
        }

        public boolean isEndRequired() {
            return true;
        }

        public void onEnd(ReadableSpan span) {
            spans.add(span.toSpanData());
        }
    }
}
