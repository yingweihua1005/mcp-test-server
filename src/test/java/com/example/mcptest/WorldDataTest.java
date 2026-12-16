package com.example.mcptest;

import com.example.mcptest.client.OpenMeteoClient;
import com.example.mcptest.config.McpServerConfig;
import com.example.mcptest.exception.BusinessException;
import com.example.mcptest.security.CallerAuth;
import com.example.mcptest.service.WorldDataService;
import com.example.mcptest.service.impl.WorldDataServiceImpl;
import com.example.mcptest.tool.WorldDataTools;
import com.sun.net.httpserver.HttpServer;
import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.autoconfigure.web.client.RestClientAutoConfiguration;
import org.springframework.boot.autoconfigure.http.HttpMessageConvertersAutoConfiguration;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;

import static org.assertj.core.api.Assertions.*;

class WorldDataTest {
    private final ConcurrentLinkedQueue<String> requests = new ConcurrentLinkedQueue<>();
    private HttpServer server;
    private ApplicationContextRunner context;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            var uri = exchange.getRequestURI();
            requests.add(URLDecoder.decode(uri.toString(), StandardCharsets.UTF_8));
            String response = uri.getQuery().contains("broken")
                    ? "{\"error\":true,\"reason\":\"sensitive-upstream-detail\"}"
                    : uri.getPath().endsWith("search")
                    ? "{\"results\":[{\"latitude\":30.2,\"longitude\":120.1}]}" : "{\"ok\":true}";
            byte[] body = response.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (exchange) {
                exchange.getResponseBody().write(body);
            }
        });
        server.start();
        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        context = new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(
                JacksonAutoConfiguration.class, HttpMessageConvertersAutoConfiguration.class, RestClientAutoConfiguration.class))
                .withUserConfiguration(WorldDataServiceImpl.class, OpenMeteoClient.class)
                .withPropertyValues("world-data.weather-url=" + base, "world-data.air-quality-url=" + base,
                        "world-data.geocoding-url=" + base, "world-data.api-key=test+key");
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void locationAndQueriesUseTheConfiguredEndpoints() {
        context.run(ctx -> {
            var world = ctx.getBean(WorldDataService.class);
            var weather = world.forecast(" 杭州 ", 7);
            assertThat(weather.at("/location/latitude").asDouble()).isEqualTo(30.2);
            assertThat(weather.at("/forecast/ok").asBoolean()).isTrue();
            assertThat(world.elevation("杭州").at("/terrain/ok").asBoolean()).isTrue();
            assertThat(world.airQuality("杭州").at("/air_quality/ok").asBoolean()).isTrue();
            assertThat(requests).hasSize(6).allMatch(url -> url.contains("apikey=test+key"));
            assertThat(requests).anyMatch(url -> url.startsWith("/v1/search?") && url.contains("name=杭州"));
            assertThat(requests).anyMatch(url -> url.startsWith("/v1/forecast?") && url.contains("forecast_days=7")
                    && url.contains("latitude=30.2") && url.contains("longitude=120.1"));
            assertThat(requests).anyMatch(url -> url.startsWith("/v1/air-quality?") && url.contains("us_aqi"));
        });
    }

    @Test
    void invalidCitySkipsNetworkAndUpstreamErrorsStayPrivate() {
        context.run(ctx -> {
            var world = ctx.getBean(WorldDataService.class);
            assertThatThrownBy(() -> world.findPlace("  ")).isInstanceOf(BusinessException.class)
                    .hasMessage("请输入有效城市名称");
            assertThat(requests).isEmpty();
            assertThatThrownBy(() -> world.findPlace("broken")).isInstanceOf(BusinessException.class)
                    .hasMessageNotContaining("sensitive-upstream-detail");
        });
    }

    @Test
    void mcpMeasuresTheActualHttpRequestsIncludingFailedResponses() {
        context.withUserConfiguration(McpServerConfig.class, WorldDataTools.class, CallerAuth.class)
                .withPropertyValues("caller.secret=test-secret").run(ctx -> {
                    List<?> tools = ctx.getBean("toolSpecifications", List.class);
                    var handler = tools.stream().map(SyncToolSpecification.class::cast)
                            .filter(spec -> spec.tool().name().equals("get_air_quality"))
                            .findFirst().orElseThrow().callHandler();
                    var ok = handler.apply(null, new CallToolRequest("get_air_quality",
                            Map.of("city", "杭州", "traceId", "test-1")));
                    assertThat(requests).hasSize(2);
                    assertThat(((TextContent) ok.content().getFirst()).text())
                            .startsWith("[mcp-timing] traceId=test-1 tool=get_air_quality upstream=")
                            .containsOnlyOnce("upstream=").doesNotContain("auth=", "db=");
                    var failed = handler.apply(null, new CallToolRequest("get_air_quality",
                            Map.of("city", "broken", "traceId", "test-2")));
                    assertThat(failed.isError()).isTrue();
                    assertThat(((TextContent) failed.content().getFirst()).text())
                            .startsWith("[mcp-timing] traceId=test-2 tool=get_air_quality upstream=")
                            .endsWith("实时数据查询失败，请稍后重试。")
                            .doesNotContain("sensitive-upstream-detail", "test+key");
                });
    }
}
