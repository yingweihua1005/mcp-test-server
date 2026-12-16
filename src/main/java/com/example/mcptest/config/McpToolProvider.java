package com.example.mcptest.config;

import com.example.mcptest.exception.BusinessException;
import com.example.mcptest.tool.McpTools;
import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import org.springaicommunity.mcp.annotation.McpTool;
import org.springaicommunity.mcp.provider.tool.SyncMcpToolProvider;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 复用注解库的扫描过程，保留每个工具对应的 Java 方法。 */
final class McpToolProvider extends SyncMcpToolProvider {
    private final Map<String, Method> methods = new HashMap<>();

    McpToolProvider(List<McpTools> tools) {
        super(List.copyOf(tools));
    }

    List<SyncToolSpecification> register(McpToolInterceptor interceptor) {
        return getToolSpecifications().stream()
                .map(spec -> interceptor.wrap(spec, methods.get(spec.tool().name())))
                .toList();
    }

    @Override
    protected McpTool doGetMcpToolAnnotation(Method method) {
        var tool = super.doGetMcpToolAnnotation(method);
        String name = tool.name().isBlank() ? method.getName() : tool.name();
        if (methods.putIfAbsent(name, method) != null) {
            throw new IllegalStateException("重复的 MCP 工具名：" + name);
        }
        return tool;
    }

    // 注解库默认透传根异常，未明确允许的异常由拦截器脱敏。
    @Override
    protected Class<? extends Throwable> doGetToolCallException() {
        return BusinessException.class;
    }
}
