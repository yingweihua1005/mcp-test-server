package com.example.mcptest.tool;

import com.example.mcptest.security.PublicTool;
import com.example.mcptest.service.WorldDataService;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.annotation.Resource;
import org.springaicommunity.mcp.annotation.McpTool;
import org.springaicommunity.mcp.annotation.McpToolParam;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(3)
public class WorldDataTools implements McpTools {

    @Resource
    private WorldDataService worldDataService;

    @PublicTool
    @McpTool(name = "find_place",
            description = "实时查询城市或地区的名称、经纬度、国家和行政区信息；输入城市名称")
    public JsonNode findPlace(@McpToolParam String city) {
        return worldDataService.findPlace(city);
    }

    @PublicTool
    @McpTool(name = "get_weather_forecast",
            description = "查询城市未来 7 天的真实天气预报，含每日温度、降水和风速；输入城市名称")
    public JsonNode forecast(@McpToolParam String city) {
        return worldDataService.forecast(city, 7);
    }

    @PublicTool
    @McpTool(name = "get_terrain_elevation",
            description = "查询城市所在地的地形海拔高度，单位米；输入城市名称")
    public JsonNode getTerrainElevation(@McpToolParam String city) {
        return worldDataService.elevation(city);
    }

    @PublicTool
    @McpTool(name = "get_air_quality",
            description = "查询城市当前空气质量 AQI、PM2.5、PM10；输入城市名称")
    public JsonNode queryAirQuality(@McpToolParam String city) {
        return worldDataService.airQuality(city);
    }
}
