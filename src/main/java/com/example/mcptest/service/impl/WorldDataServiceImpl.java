package com.example.mcptest.service.impl;

import com.example.mcptest.client.OpenMeteoClient;
import com.example.mcptest.exception.BusinessException;
import com.example.mcptest.service.WorldDataService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import org.springframework.stereotype.Service;

@Service
public class WorldDataServiceImpl implements WorldDataService {
    private final OpenMeteoClient client;

    public WorldDataServiceImpl(OpenMeteoClient client) {
        this.client = client;
    }

    @Override
    public JsonNode findPlace(String city) {
        if (city == null || city.isBlank() || city.length() > 80) {
            throw new BusinessException("请输入有效城市名称");
        }
        return client.findPlace(city.strip());
    }

    @Override
    public JsonNode forecast(String city, int days) {
        if (days < 1 || days > 7) {
            throw new BusinessException("预报天数必须在 1 到 7 天之间");
        }
        var place = resolveCity(city);
        return withLocation(place, "forecast", client.forecast(place, days));
    }

    @Override
    public JsonNode elevation(String city) {
        var place = resolveCity(city);
        return withLocation(place, "terrain", client.elevation(place));
    }

    @Override
    public JsonNode airQuality(String city) {
        var place = resolveCity(city);
        return withLocation(place, "air_quality", client.airQuality(place));
    }

    private JsonNode resolveCity(String city) {
        JsonNode place = findPlace(city).path("results").path(0);
        if (!place.hasNonNull("latitude") || !place.hasNonNull("longitude")) {
            throw new BusinessException("未找到城市：" + city);
        }
        return place;
    }

    private JsonNode withLocation(JsonNode place, String field, JsonNode data) {
        var result = JsonNodeFactory.instance.objectNode();
        result.set("location", place);
        result.set(field, data);
        return result;
    }
}
