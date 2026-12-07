package com.example.mcptest;

import org.slf4j.MDC;

import java.util.Map;

/**
 * 跨进程链路追踪辅助（P3-8 可观测性补强）。
 *
 * <p>背景：调用方 agent 服务（8080）与本服务（8081）是两个进程，诊断面板上一次
 * 订单查询只能看到调用方观测的总耗时，MCP server 内部（身份校验、DB 查询）各段不可见，
 * 排障只能靠 turnId 人工对日志。
 *
 * <p>机制：<b>可选工具参数 traceId</b> 作为传播通道（与 callerToken 同款注入模式）——
 * 调用方在工具入参里注入轮次追踪 ID；本服务读到后：
 * <ol>
 *   <li>写入 MDC，本线程后续所有日志自动携带 traceId（配合 logging.pattern 的 %X{traceId}）；</li>
 *   <li>handler 用 {@link #mark()} 分段计时（身份校验 / DB / 上游 HTTP）；</li>
 *   <li>{@link #timingLine(String)} 生成一行 {@code [mcp-timing] ...} 前缀，
 *       <b>仅当调用方传了 traceId 时</b>才附加到文本返回的最前面（放头部保证不被
 *       调用方 512 字截断挤掉）。</li>
 * </ol>
 *
 * <p><b>兼容性契约</b>：agent-platform 等共用调用方不传 traceId → 返回内容字节级不变、
 * schema 仅多一个可选参数（required 不变），对共用调用方零破坏。
 */
final class Traced implements AutoCloseable {

    private final String traceId;
    private final String tool;
    private final long start;
    private long last;

    private Traced(String traceId, String tool) {
        this.traceId = traceId;
        this.tool = tool;
        this.start = System.nanoTime();
        this.last = this.start;
    }

    static Traced start(Map<String, Object> args, String tool) {
        Object id = args == null ? null : args.get("traceId");
        String traceId = id == null ? "" : String.valueOf(id);
        if (!traceId.isEmpty()) {
            MDC.put("traceId", traceId);
        }
        return new Traced(traceId, tool);
    }

    /** 距上一次 {@link #mark()} 的毫秒数（分段计时）。 */
    long mark() {
        long now = System.nanoTime();
        long ms = (now - last) / 1_000_000L;
        last = now;
        return ms;
    }

    String traceId() {
        return traceId;
    }

    /**
     * 仅当调用方传入 traceId 时，返回一行耗时前缀（含汇总日志）；否则返回空串，
     * 返回内容与历史版本完全一致。
     */
    String timingLine(String segments) {
        if (traceId.isEmpty()) {
            return "";
        }
        long total = (System.nanoTime() - start) / 1_000_000L;
        McpTestApplication.logTiming(tool, traceId, segments, total);
        return "[mcp-timing] traceId=" + traceId + " tool=" + tool
                + (segments == null || segments.isBlank() ? "" : " " + segments)
                + " total=" + total + "ms\n";
    }

    @Override
    public void close() {
        MDC.remove("traceId");
    }
}
