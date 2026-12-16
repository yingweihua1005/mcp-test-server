package com.example.mcptest.config;

import com.example.mcptest.exception.BusinessException;
import com.example.mcptest.exception.TicketDataNotInitializedException;
import com.example.mcptest.observability.Traced;
import com.example.mcptest.security.CallerAuth;
import com.example.mcptest.security.CallerContext;
import com.example.mcptest.security.PublicTool;
import com.fasterxml.jackson.databind.JsonNode;
import io.modelcontextprotocol.json.schema.JsonSchemaValidator;
import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.server.McpSyncServerExchange;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.JsonSchema;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import io.modelcontextprotocol.spec.McpSchema.Tool;
import io.modelcontextprotocol.spec.McpSchema.ToolAnnotations;
import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springaicommunity.mcp.method.tool.utils.JsonParser;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;

final class McpToolInterceptor {
    private static final Logger log = LoggerFactory.getLogger(McpToolInterceptor.class);
    private static final ToolAnnotations READ_ONLY = new ToolAnnotations(null, true, false, true, false, false);
    private static final JsonSchemaValidator VALIDATOR = JsonSchemaValidator.getDefault();

    @Resource
    private CallerAuth callerAuth;

    SyncToolSpecification wrap(SyncToolSpecification spec, Method method) {
        boolean requireAuth = !method.isAnnotationPresent(PublicTool.class);
        boolean text = method.getReturnType() == String.class;
        Tool tool = definition(spec.tool(), requireAuth);
        var rules = JsonParser.convertObjectToMap(tool.inputSchema());
        return SyncToolSpecification.builder().tool(tool).callHandler((exchange, request) -> {
            if (request.arguments() == null) {
                request = new CallToolRequest(request.name(), Map.of(), request.meta());
            }
            if (!VALIDATOR.validate(rules, request.arguments()).valid()) {
                return error("工具参数不符合要求，请检查必填字段、参数类型和字段名称。");
            }
            return invoke(spec, exchange, request, requireAuth, text);
        }).build();
    }

    // 只在对外 Schema 中公开公共参数，工具方法只接收业务参数。
    private Tool definition(Tool tool, boolean requireAuth) {
        var input = tool.inputSchema();
        var fields = new LinkedHashMap<>(input.properties());
        if (requireAuth) {
            fields.put("callerToken", Map.of("type", "string", "description", CallerAuth.TOKEN_DESCRIPTION));
        }
        fields.put("traceId", Map.of("type", "string", "description", Traced.TRACE_DESCRIPTION));
        var schema = new JsonSchema(input.type(), fields, input.required(), false, input.defs(), input.definitions());
        return new Tool(tool.name(), null, tool.description(), schema, tool.outputSchema(), READ_ONLY, tool.meta());
    }

    private CallToolResult invoke(SyncToolSpecification spec, McpSyncServerExchange exchange,
                                  CallToolRequest request, boolean requireAuth, boolean text) {
        String name = spec.tool().name();
        var params = new LinkedHashMap<>(request.arguments());
        String traceId = (String) params.remove("traceId");
        String token = (String) params.remove("callerToken");
        try (var trace = new Traced(traceId, name)) {
            Long userId = null;
            if (requireAuth) {
                try (var timing = Traced.measure("auth")) {
                    userId = callerAuth.verify(token);
                }
                if (userId == null) {
                    return error("调用方身份校验失败，拒绝查询。请通过正规客服渠道发起请求。");
                }
                logQuery(name, userId, params);
            }
            try (var caller = new CallerContext(userId)) {
                var businessRequest = new CallToolRequest(name, params, request.meta());
                var result = spec.callHandler().apply(exchange, businessRequest);
                if (text || Boolean.TRUE.equals(result.isError())) {
                    return result;
                }
                return response(name, result, trace.timingLine());
            } catch (RuntimeException e) {
                return failure(name, trace, e);
            }
        }
    }

    private void logQuery(String name, long userId, Map<String, Object> params) {
        // 只记录查询编号，避免新增参数时把敏感字段写入日志。
        if (params.containsKey("orderId")) {
            log.info("TEST_MCP_TOOL_CALL {} orderId={} callerUserId={}", name, params.get("orderId"), userId);
        } else if (params.containsKey("ticketNo")) {
            log.info("TEST_MCP_TOOL_CALL {} ticketNo={} callerUserId={}", name, params.get("ticketNo"), userId);
        }
    }

    private CallToolResult response(String name, CallToolResult result, String timing) {
        String text = ((TextContent) result.content().getFirst()).text();
        JsonNode body = JsonParser.fromJson(text, JsonNode.class);
        // list_orders 等工具保留原来的结构化字段名，文本仍是数组。
        Object structured = body;
        if (body.isArray()) {
            String key = name.startsWith("list_") ? name.substring("list_".length()) : "items";
            structured = Map.of(key, body);
        }
        return CallToolResult.builder().structuredContent(structured).addTextContent(timing + text).build();
    }

    private CallToolResult failure(String name, Traced trace, RuntimeException e) {
        // 注解库包装了目标方法异常，只允许明确的业务提示返回客户端。
        Throwable cause = e.getCause() == null ? e : e.getCause();
        if (cause instanceof BusinessException || cause instanceof TicketDataNotInitializedException) {
            return error(trace.timingLine() + cause.getMessage());
        }
        log.error("MCP query failed: tool={}", name, e);
        return error("查询失败，请稍后重试。");
    }

    private CallToolResult error(String message) {
        return CallToolResult.builder().isError(true).addTextContent(message).build();
    }
}
