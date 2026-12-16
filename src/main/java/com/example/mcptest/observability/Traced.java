package com.example.mcptest.observability;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import java.util.LinkedHashMap;
import java.util.Map;

import static java.util.concurrent.TimeUnit.NANOSECONDS;

/** 当前同步调用的分段耗时；一次调用中多条 SQL 或多次 HTTP 请求分别累加。 */
public final class Traced implements AutoCloseable {
    public static final String TRACE_DESCRIPTION = "链路追踪 ID，由调用方自动注入，调用方无需提供";
    private static final Logger log = LoggerFactory.getLogger(Traced.class);
    private static final ThreadLocal<Traced> CURRENT = new ThreadLocal<>();

    private final Traced parent = CURRENT.get();
    private final String previous = MDC.get("traceId");
    private final long start = System.nanoTime();
    private final Map<String, Long> nanos = new LinkedHashMap<>();
    private final String traceId;
    private final String tool;

    public Traced(String traceId, String tool) {
        this.traceId = traceId;
        this.tool = tool;
        CURRENT.set(this);
        if (traceId == null || traceId.isBlank()) {
            MDC.remove("traceId");
        } else {
            MDC.put("traceId", traceId);
        }
    }

    public interface Segment extends AutoCloseable {
        @Override
        void close();
    }

    public static Segment measure(String name) {
        var trace = CURRENT.get();
        if (trace == null || trace.traceId == null || trace.traceId.isBlank()) {
            return () -> {};
        }
        long begin = System.nanoTime();
        return () -> trace.nanos.merge(name, System.nanoTime() - begin, Long::sum);
    }

    public String timingLine() {
        if (traceId == null || traceId.isBlank()) {
            return "";
        }
        long total = NANOSECONDS.toMillis(System.nanoTime() - start);
        var line = new StringBuilder("traceId=").append(traceId).append(" tool=").append(tool);
        nanos.forEach((key, time) -> line.append(' ').append(key).append('=').append(NANOSECONDS.toMillis(time)).append("ms"));
        line.append(" total=").append(total).append("ms");
        log.info("TEST_MCP_TIMING {}", line);
        return "[mcp-timing] " + line + "\n";
    }

    @Override
    public void close() {
        if (parent == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(parent);
        }
        if (previous == null) {
            MDC.remove("traceId");
        } else {
            MDC.put("traceId", previous);
        }
    }
}
