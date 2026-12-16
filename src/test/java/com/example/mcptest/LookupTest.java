package com.example.mcptest;

import com.example.mcptest.security.CallerContext;
import com.example.mcptest.security.DevTokenPrinter;
import com.example.mcptest.service.OrderService;
import com.example.mcptest.service.TicketService;
import com.example.mcptest.tool.OrderTools;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "spring.datasource.url=jdbc:h2:mem:orders;MODE=MySQL",
        "spring.datasource.username=sa", "spring.datasource.password=",
        "csdb.url=jdbc:h2:mem:tickets;MODE=MySQL;DB_CLOSE_DELAY=-1", "csdb.user=sa", "csdb.password=",
        "caller.secret=test-secret"})
class LookupTest {
    @Autowired List<SyncToolSpecification> tools;
    @Autowired OrderTools orderTools;
    @Resource OrderService orders;
    @Resource TicketService tickets;
    @Autowired @Qualifier("ticketDb") JdbcClient ticketDb;
    @Autowired ObjectMapper json;

    @Test
    void sameThreadRestoresCallerAfterSuccessAndBusinessFailure() {
        var handler = tools.stream().filter(spec -> spec.tool().name().equals("get_order"))
                .findFirst().orElseThrow().callHandler();
        var mine = new CallToolRequest("get_order",
                Map.of("orderId", "A100", "callerToken", DevTokenPrinter.sign(2, "test-secret"), "traceId", "child"));
        var other = new CallToolRequest("get_order",
                Map.of("orderId", "A100", "callerToken", DevTokenPrinter.sign(6, "test-secret")));

        try (var parent = new CallerContext(7L); var trace = MDC.putCloseable("traceId", "parent")) {
            var result = handler.apply(null, mine);
            var order = json.valueToTree(result.structuredContent());
            assertThat(order.path("orderNo").asText()).isEqualTo("A100");
            assertThat(order.path("placedAt").asText()).isEqualTo("2026-11-03 08:25:00");
            assertThat(((TextContent) result.content().getFirst()).text())
                    .startsWith("[mcp-timing] traceId=child tool=get_order auth=")
                    .containsOnlyOnce(" db=").doesNotContain("upstream=");
            assertThat(MDC.get("traceId")).isEqualTo("parent");
            assertThat(CallerContext.getUserId()).isEqualTo(7);
            var denied = handler.apply(null, other);
            assertThat(denied.isError()).isTrue();
            assertThat(denied.structuredContent()).isNull();
            assertThat(((TextContent) denied.content().getFirst()).text()).contains("订单 A100 不存在或不属于当前用户");
            assertThat(MDC.get("traceId")).isEqualTo("parent");
            assertThat(CallerContext.getUserId()).isEqualTo(7);
        }
        assertThatIllegalStateException().isThrownBy(orderTools::listOrders);
    }

    @Test
    void orderDetailsAndListsUseTheMigratedOwnerAndPreserveDateFormats() {
        assertThat(orders.find("A100", 6)).isEmpty();
        var order = json.valueToTree(orders.find("A100", 2).orElseThrow());
        assertThat(order.path("placedAt").asText()).isEqualTo("2026-11-03 08:25:00");
        assertThat(order.path("totalCents").asInt()).isEqualTo(77040);
        assertThat(order.path("products").size()).isEqualTo(2);
        assertThat(order.at("/logistics/events/0/time").asText()).isEqualTo("2026-11-03 10:25:00");
        assertThat(order.has("customerUserId")).isFalse();
        assertThat(orders.listFor(6)).hasSize(20).allMatch(row -> "陈女士".equals(row.recipient()));
        assertThat(orders.listFor(2)).hasSize(50);
    }

    @Test
    void ticketLookupUsesSeparateDatabaseAndFiltersByOwner() {
        ticketDb.sql("""
                CREATE TABLE cs_ticket AS SELECT 'T1' ticket_no, 6 user_id, CAST(NULL AS VARCHAR) order_no,
                    '咨询' type, '标题' title, '内容' content, 'OPEN' status,
                    TIMESTAMP '2026-11-10 10:00:00' created_at, TIMESTAMP '2026-11-10 10:01:10' updated_at
                """).update();
        var ticket = tickets.find("T1", 6).orElseThrow();
        assertThat(ticket.orderNo()).isNull();
        assertThat(ticket.createdAt()).isEqualTo("2026-11-10T10:00");
        assertThat(ticket.updatedAt()).isEqualTo("2026-11-10T10:01:10");
        assertThat(tickets.listFor(6)).containsExactly(ticket);
        assertThat(tickets.find("T1", 7)).isEmpty();
        assertThat(tickets.listFor(7)).isEmpty();
    }
}
