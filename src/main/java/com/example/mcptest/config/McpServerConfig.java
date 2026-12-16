package com.example.mcptest.config;

import com.example.mcptest.tool.McpTools;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.server.transport.HttpServletSseServerTransportProvider;
import io.modelcontextprotocol.server.transport.HttpServletStreamableServerTransportProvider;
import org.springframework.boot.web.servlet.ServletRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import java.util.List;

@Configuration(proxyBeanMethods = false)
@Import(McpToolInterceptor.class)
public class McpServerConfig {
    @Bean
    List<SyncToolSpecification> toolSpecifications(List<McpTools> tools, McpToolInterceptor interceptor) {
        return new McpToolProvider(tools).register(interceptor);
    }

    @Bean
    ServletRegistrationBean<HttpServletStreamableServerTransportProvider> streamableServlet() {
        var transport = HttpServletStreamableServerTransportProvider.builder().mcpEndpoint("/mcp").build();
        return new ServletRegistrationBean<>(transport, "/mcp");
    }

    @Bean
    ServletRegistrationBean<HttpServletSseServerTransportProvider> sseServlet() {
        var transport = HttpServletSseServerTransportProvider.builder()
                .sseEndpoint("/sse").messageEndpoint("/message").build();
        return new ServletRegistrationBean<>(transport, "/sse", "/message");
    }

    @Bean
    McpSyncServer streamableServer(ServletRegistrationBean<HttpServletStreamableServerTransportProvider> servlet,
                                   List<SyncToolSpecification> tools) {
        return McpServer.sync(servlet.getServlet()).serverInfo("agent-test-tools", "1.0.0").tools(tools).build();
    }

    @Bean
    McpSyncServer sseServer(ServletRegistrationBean<HttpServletSseServerTransportProvider> servlet,
                            List<SyncToolSpecification> tools) {
        return McpServer.sync(servlet.getServlet()).serverInfo("agent-test-tools", "1.0.0").tools(tools).build();
    }
}
