package com.example.mcptest.client;

import com.example.mcptest.exception.BusinessException;
import com.example.mcptest.observability.Traced;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.HashMap;
import java.util.Map;

@Component
public class OpenMeteoClient {
    private static final Logger log = LoggerFactory.getLogger(OpenMeteoClient.class);
    private final RestClient client;
    private final String weatherUrl;
    private final String geocodingUrl;
    private final String airQualityUrl;
    private final String apiKey;

    public OpenMeteoClient(
            RestClient.Builder builder,
            @Value("${world-data.weather-url:https://api.open-meteo.com}") String weatherUrl,
            @Value("${world-data.geocoding-url:https://geocoding-api.open-meteo.com}") String geocodingUrl,
            @Value("${world-data.air-quality-url:https://air-quality-api.open-meteo.com}") String airQualityUrl,
            @Value("${world-data.api-key:}") String apiKey) {
        this.client = builder.build();
        this.weatherUrl = weatherUrl;
        this.geocodingUrl = geocodingUrl;
        this.airQualityUrl = airQualityUrl;
        this.apiKey = apiKey;
    }

    public JsonNode findPlace(String city) {
        return get(geocodingUrl + "/v1/search", Map.of("name", city, "count", "5", "language", "zh"));
    }

    public JsonNode forecast(JsonNode place, int days) {
        return atPlace(place, weatherUrl + "/v1/forecast", Map.of(
                "daily", "weather_code,temperature_2m_max,temperature_2m_min,precipitation_sum,"
                        + "precipitation_probability_max,wind_speed_10m_max",
                "current", "temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m",
                "forecast_days", Integer.toString(days), "timezone", "auto"));
    }

    public JsonNode elevation(JsonNode place) {
        return atPlace(place, weatherUrl + "/v1/elevation", Map.of());
    }

    public JsonNode airQuality(JsonNode place) {
        return atPlace(place, airQualityUrl + "/v1/air-quality",
                Map.of("current", "us_aqi,pm2_5,pm10", "timezone", "auto"));
    }

    private JsonNode atPlace(JsonNode place, String url, Map<String, String> options) {
        var params = new HashMap<>(options);
        params.put("latitude", place.get("latitude").asText());
        params.put("longitude", place.get("longitude").asText());
        return get(url, params);
    }

    private JsonNode get(String url, Map<String, String> params) {
        var uri = UriComponentsBuilder.fromUriString(url);
        var values = new HashMap<>(params);
        if (!apiKey.isBlank()) {
            values.put("apikey", apiKey);
        }
        values.keySet().forEach(key -> uri.queryParam(key, "{" + key + "}"));
        try (var timing = Traced.measure("upstream")) {
            JsonNode result = client.get().uri(uri.build(values)).retrieve().body(JsonNode.class);
            if (result == null || result.path("error").asBoolean()) {
                throw new BusinessException("实时数据查询失败，请稍后重试。");
            }
            return result;
        } catch (RestClientException e) {
            // 异常可能包含带 API key 的 URL，不对调用方透传。
            log.warn("Open-Meteo request failed: {}", e.getClass().getSimpleName());
            throw new BusinessException("实时数据查询失败，请稍后重试。");
        }
    }
}
