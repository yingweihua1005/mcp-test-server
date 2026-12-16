package com.example.mcptest.security;

import com.example.mcptest.config.McpServerConfig;
import com.example.mcptest.dto.TicketView;
import com.example.mcptest.exception.BusinessException;
import com.example.mcptest.repository.TicketRepository;
import com.example.mcptest.service.OrderService;
import com.example.mcptest.service.TicketService;
import com.example.mcptest.service.WorldDataService;
import com.example.mcptest.service.impl.TicketServiceImpl;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientSseClientTransport;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import javax.sql.DataSource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.sql.SQLException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@SpringBootTest(classes = McpToolsTest.TestServer.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"server.address=127.0.0.1", "caller.secret=test-secret", "server.shutdown=immediate"})
class McpToolsTest {
    @Configuration
    @EnableAutoConfiguration(exclude = DataSourceAutoConfiguration.class)
    @Import({McpServerConfig.class, CallerAuth.class})
    @ComponentScan("com.example.mcptest.tool")
    static class TestServer {}

    @LocalServerPort int port;
    @MockitoBean OrderService orders;
    @MockitoBean TicketService tickets;
    @MockitoBean WorldDataService world;

    private final ObjectMapper json = new ObjectMapper();
    private final String token = DevTokenPrinter.sign(6, "test-secret");
    private McpSyncClient client;

    @BeforeEach
    void connect() {
        var transport = HttpClientStreamableHttpTransport.builder("http://127.0.0.1:" + port).endpoint("/mcp").build();
        client = McpClient.sync(transport).requestTimeout(Duration.ofSeconds(5)).build();
        client.initialize();
    }

    @AfterEach
    void close() {
        client.close();
    }

    private CallToolResult call(String name, Map<String, Object> arguments) {
        return client.callTool(new CallToolRequest(name, arguments));
    }

    private String text(CallToolResult result) {
        return ((TextContent) result.content().getFirst()).text();
    }

    @Test
    void bothTransportsExposeTheSameStrictReadOnlyTools() {
        var tools = client.listTools().tools();
        assertThat(tools).extracting(Tool::name).containsExactly("get_order", "list_orders", "get_ticket",
                "list_tickets", "find_place", "get_weather_forecast", "get_terrain_elevation", "get_air_quality",
                "sum_amounts", "echo_ping");
        for (var tool : tools) {
            assertThat(tool.annotations().readOnlyHint()).isTrue();
            assertThat(tool.annotations().destructiveHint()).isFalse();
            assertThat(tool.inputSchema().additionalProperties()).isFalse();
            assertThat(tool.inputSchema().properties()).containsKey("traceId");
            assertThat(tool.inputSchema().required()).doesNotContain("traceId", "callerToken");
        }
        assertThat(tools.getFirst().inputSchema().required()).containsExactly("orderId");
        assertThat(tools.getFirst().inputSchema().properties()).containsOnlyKeys("orderId", "callerToken", "traceId");
        var transport = HttpClientSseClientTransport.builder("http://127.0.0.1:" + port).sseEndpoint("/sse").build();
        try (var sse = McpClient.sync(transport).requestTimeout(Duration.ofSeconds(5)).build()) {
            sse.initialize();
            assertThat(sse.listTools().tools()).isEqualTo(tools);
            assertThat(text(sse.callTool(new CallToolRequest("echo_ping", Map.of("text", "原样返回")))))
                    .isEqualTo("原样返回");
        }
    }

    @Test
    void publicToolsDoNotAcceptIdentityAndEchoKeepsItsTextFormat() {
        assertThat(call("find_place", Map.of("city", "杭州", "callerToken", token)).isError()).isTrue();
        var echo = call("echo_ping", Map.of("text", "[1,2]", "traceId", "echo"));
        assertThat(text(echo)).isEqualTo("[1,2]");
        assertThat(echo.structuredContent()).isNull();
        verifyNoInteractions(world);
    }

    @Test
    void missingOrForgedIdentityNeverReachesStorage() {
        assertThat(call("get_order", Map.of("orderId", "O1")).isError()).isTrue();
        assertThat(call("list_orders", null).isError()).isTrue();
        assertThat(call("get_ticket", Map.of("ticketNo", "T1", "callerToken", "bad")).isError()).isTrue();
        assertThat(call("list_tickets", Map.of()).isError()).isTrue();
        verifyNoInteractions(orders, tickets);
    }

    @Test
    void authenticatedQueriesPassVerifiedUserAndPreserveTextAndStructuredResults() throws Exception {
        var row = new TicketView("T1", 6L, null, "售后", "查询", "内容", "OPEN", null, null);
        when(tickets.find("T1", 6L)).thenReturn(Optional.of(row));
        when(tickets.listFor(6L)).thenReturn(List.of(row));
        var ticket = call("get_ticket", Map.of("ticketNo", "T1", "callerToken", token));
        assertThat(json.readValue(text(ticket), TicketView.class)).isEqualTo(row);
        assertThat(json.valueToTree(ticket.structuredContent()).path("ticketNo").asText()).isEqualTo("T1");
        var list = call("list_tickets", Map.of("callerToken", token));
        assertThat(json.readTree(text(list))).isEqualTo(json.valueToTree(list.structuredContent()).get("tickets"));
        assertThat(call("get_order", Map.of("orderId", "O1", "callerToken", token)).isError()).isTrue();
        verify(orders).find("O1", 6L);
        var result = call("list_orders", Map.of("callerToken", token, "traceId", "test-1"));
        assertThat(text(result)).startsWith("[mcp-timing] traceId=test-1 tool=list_orders auth=").endsWith("\n[]");
        assertThat(result.structuredContent()).isEqualTo(Map.of("orders", List.of()));
        verify(orders).listFor(6L);
    }

    @Test
    void missingTicketTableReturnsSetupHintInsteadOfRootSqlError() throws SQLException {
        var db = mock(DataSource.class);
        when(db.getConnection()).thenThrow(new SQLException("private SQL details", "42S02", 1146));
        var service = new TicketServiceImpl(new TicketRepository(JdbcClient.create(db)));
        when(tickets.listFor(6L)).thenAnswer(call -> service.listFor(6L));
        var result = call("list_tickets", Map.of("callerToken", token));
        assertThat(result.isError()).isTrue();
        assertThat(text(result)).contains("工单数据未初始化").doesNotContain("private SQL details");
    }

    @Test
    void unexpectedDatabaseFailuresAreNotReturnedToTheCaller() {
        when(orders.listFor(6L)).thenThrow(new IllegalStateException("private SQL details"));
        var result = call("list_orders", Map.of("callerToken", token));
        assertThat(result.isError()).isTrue();
        assertThat(text(result)).isNotBlank().doesNotContain("private SQL details");
    }

    @Test
    void weatherBindsCityAndReturnsBothFormats() {
        when(world.forecast("杭州", 7)).thenReturn(json.createObjectNode().put("days", 7));
        var result = call("get_weather_forecast", Map.of("city", "杭州"));
        assertThat(text(result)).isEqualTo("{\"days\":7}");
        assertThat(result.structuredContent()).isEqualTo(Map.of("days", 7));
    }

    @Test
    void worldDataFailuresExposeValidationMessagesButHideUpstreamDetails() {
        when(world.elevation("未知")).thenThrow(new BusinessException("未找到城市：未知"));
        when(world.airQuality("杭州")).thenThrow(new IllegalArgumentException("private URL"));
        var missing = call("get_terrain_elevation", Map.of("city", "未知"));
        assertThat(missing.isError()).isTrue();
        assertThat(text(missing)).isEqualTo("未找到城市：未知");
        var failure = call("get_air_quality", Map.of("city", "杭州", "traceId", "test-2"));
        assertThat(failure.isError()).isTrue();
        assertThat(text(failure)).isEqualTo("查询失败，请稍后重试。").doesNotContain("private URL");
    }

    @Test
    void invalidArgumentsFailBeforeConversionOrServiceCalls() {
        assertThat(call("echo_ping", Map.of()).isError()).isTrue();
        assertThat(call("sum_amounts", Map.of("a", 1)).isError()).isTrue();
        assertThat(call("sum_amounts", Map.of("a", "1", "b", 2)).isError()).isTrue();
        assertThat(call("find_place", Map.of("city", 1)).isError()).isTrue();
        assertThat(call("list_orders", Map.of("callerToken", token, "userId", 7)).isError()).isTrue();
        verifyNoInteractions(orders, world);
    }

    @Test
    void decimalAmountsDoNotAccumulateBinaryRoundingErrors() {
        assertThat(text(call("sum_amounts", Map.of("a", 0.1, "b", 0.2)))).isEqualTo("0.3");
    }
}
