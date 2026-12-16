package com.example.mcptest;

import com.example.mcptest.config.McpServerConfig;
import com.example.mcptest.security.CallerAuth;
import com.example.mcptest.security.CallerContext;
import com.example.mcptest.security.DevTokenPrinter;
import com.example.mcptest.security.PublicTool;
import com.example.mcptest.tool.McpTools;
import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.springaicommunity.mcp.annotation.McpTool;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

@SpringJUnitConfig({McpServerConfig.class, CallerAuth.class, ToolRegistrationTest.ExtraTools.class})
@TestPropertySource(properties = "caller.secret=test-secret")
class ToolRegistrationTest {
    @Resource List<SyncToolSpecification> toolSpecifications;
    @Resource ExtraTools extraTools;

    static class ExtraTools implements McpTools {
        int calls;

        @McpTool(name = "who_am_i")
        public String identity() {
            calls++;
            return Long.toString(CallerContext.getUserId());
        }

        @PublicTool
        @McpTool
        public Map<String, Boolean> status() {
            assertThatIllegalStateException().isThrownBy(CallerContext::getUserId);
            return Map.of("ok", true);
        }
    }

    @Test
    void newToolsDefaultToAuthenticationRegardlessOfTheirReturnType() {
        assertThat(toolSpecifications).extracting(s -> s.tool().name()).containsExactly("who_am_i", "status");
        var identity = toolSpecifications.getFirst();
        assertThat(identity.tool().inputSchema().properties()).containsKey("callerToken");
        var denied = identity.callHandler().apply(null, new CallToolRequest("who_am_i", Map.of()));
        assertThat(denied.isError()).isTrue();
        assertThat(extraTools.calls).isZero();

        var signed = new CallToolRequest("who_am_i", Map.of("callerToken",
                DevTokenPrinter.sign(6, "test-secret"), "traceId", "text"));
        var result = identity.callHandler().apply(null, signed);
        assertThat(((TextContent) result.content().getFirst()).text()).isEqualTo("6");
        assertThat(result.structuredContent()).isNull();

        var status = toolSpecifications.getLast();
        assertThat(status.tool().inputSchema().properties()).doesNotContainKey("callerToken");
        try (var parent = new CallerContext(7L)) {
            var reply = status.callHandler().apply(null, new CallToolRequest("status", Map.of()));
            assertThat(reply.structuredContent().toString()).isEqualTo("{\"ok\":true}");
            assertThat(CallerContext.getUserId()).isEqualTo(7L);
        }
    }
}
