package com.example.mcptest.service;

import com.fasterxml.jackson.databind.JsonNode;

public interface WorldDataService {
    JsonNode findPlace(String city);

    JsonNode forecast(String city, int days);

    JsonNode elevation(String city);

    JsonNode airQuality(String city);
}
