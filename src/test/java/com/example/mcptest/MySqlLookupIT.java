package com.example.mcptest;

import com.example.mcptest.security.DevTokenPrinter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** 显式运行，使用 application.yml 中的两个现有 MySQL 数据源，全程只查询。 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.address=127.0.0.1", "spring.flyway.enabled=false", "spring.sql.init.mode=never",
        "spring.datasource.hikari.read-only=true"})
class MySqlLookupIT {
    @LocalServerPort int port;
    @Value("${caller.secret}") String secret;
    @Autowired JdbcClient orderDb;
    @Autowired @Qualifier("ticketDb") JdbcClient ticketDb;
    @Autowired ObjectMapper json;
    private McpSyncClient client;
    private String token;

    @BeforeEach
    void connect() {
        token = DevTokenPrinter.sign(6, secret);
        var transport = HttpClientStreamableHttpTransport.builder("http://127.0.0.1:" + port).endpoint("/mcp").build();
        client = McpClient.sync(transport).build();
        client.initialize();
    }

    @AfterEach
    void close() {
        client.close();
    }

    @Test
    void ordersMatchMySqlAndRejectAnotherUser() {
        var expected = orderDb.sql("""
                SELECT order_no FROM `order` WHERE customer_user_id = 6
                ORDER BY placed_at DESC, id DESC LIMIT 50
                """).query(String.class).list();
        assertThat(expected).isNotEmpty();
        var rows = call("list_orders", Map.of("callerToken", token)).path("orders");
        assertThat(rows.findValuesAsText("orderNo")).containsExactlyElementsOf(expected);

        String number = expected.getFirst();
        var order = call("get_order", Map.of("orderId", number, "callerToken", token));
        assertThat(order.path("orderNo").asText()).isEqualTo(number);
        assertThat(order.path("totalCents").asInt()).isEqualTo(orderDb.sql(
                "SELECT total_cents FROM `order` WHERE order_no = ? AND customer_user_id = 6")
                .param(number).query(Integer.class).single());
        assertRejected("get_order", "orderId", number);
    }

    @Test
    void ticketsMatchMySqlAndRejectAnotherUser() {
        var expected = ticketDb.sql("""
                SELECT ticket_no FROM cs_ticket WHERE user_id = 6 ORDER BY created_at DESC LIMIT 20
                """).query(String.class).list();
        assertThat(expected).isNotEmpty();
        var rows = call("list_tickets", Map.of("callerToken", token)).path("tickets");
        assertThat(rows.findValuesAsText("ticketNo")).containsExactlyInAnyOrderElementsOf(expected);

        String number = expected.getFirst();
        var ticket = call("get_ticket", Map.of("ticketNo", number, "callerToken", token));
        assertThat(ticket.path("ticketNo").asText()).isEqualTo(number);
        assertThat(ticket.path("userId").asLong()).isEqualTo(6);
        assertRejected("get_ticket", "ticketNo", number);
    }

    private JsonNode call(String name, Map<String, Object> arguments) {
        var result = client.callTool(new CallToolRequest(name, arguments));
        assertThat(result.isError()).as(name).isNotEqualTo(true);
        return json.valueToTree(result.structuredContent());
    }

    private void assertRejected(String tool, String field, String number) {
        var arguments = Map.<String, Object>of(field, number, "callerToken", DevTokenPrinter.sign(7, secret));
        var denied = client.callTool(new CallToolRequest(tool, arguments));
        assertThat(denied.isError()).isTrue();
        assertThat(denied.structuredContent()).isNull();
    }
}
