package com.example.mcptest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

@Service
public class WorldDataService {
 private final ObjectMapper json;
 private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
 @Value("${world-data.api-key:}") private String apiKey;
 @Value("${world-data.weather-url:https://api.open-meteo.com}") private String weatherUrl;
 @Value("${world-data.geocoding-url:https://geocoding-api.open-meteo.com}") private String geocodingUrl;
 @Value("${world-data.air-quality-url:https://air-quality-api.open-meteo.com}") private String airQualityUrl;
 WorldDataService(ObjectMapper json){this.json=json;}
 private String enc(String value){return URLEncoder.encode(value,StandardCharsets.UTF_8);}
 private JsonNode get(String base,String path,Map<String,String> params){
  StringBuilder url=new StringBuilder(base).append(path).append('?');
  params.forEach((key,value)->url.append(enc(key)).append('=').append(enc(value)).append('&'));
  if(!apiKey.isBlank())url.append("apikey=").append(enc(apiKey));
  try{
   HttpRequest request=HttpRequest.newBuilder(URI.create(url.toString())).timeout(Duration.ofSeconds(12)).GET().build();
   HttpResponse<String> response=http.send(request,HttpResponse.BodyHandlers.ofString());
   if(response.statusCode()!=200)throw new IllegalStateException("上游数据服务返回 HTTP "+response.statusCode());
   JsonNode result=json.readTree(response.body());
   if(result.path("error").asBoolean(false))throw new IllegalStateException(result.path("reason").asText("上游数据服务失败"));
   return result;
  }catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException("上游查询被中断",e);}
   catch(Exception e){throw new IllegalStateException("实时数据查询失败："+e.getMessage(),e);}
 }
 public JsonNode findPlace(String city){
  if(city==null||city.isBlank()||city.length()>80)throw new IllegalArgumentException("请输入有效城市名称");
  return get(geocodingUrl,"/v1/search",Map.of("name",city.trim(),"count","5","language","zh"));
 }
 private JsonNode coordinates(String city){
  JsonNode results=findPlace(city).path("results");
  if(!results.isArray()||results.isEmpty())throw new IllegalArgumentException("未找到城市："+city);
  return results.get(0);
 }
 private Map<String,String> coords(JsonNode place){return Map.of("latitude",place.path("latitude").asText(),"longitude",place.path("longitude").asText());}
 public JsonNode forecast(String city,int days){
  if(days<1||days>7)throw new IllegalArgumentException("预报天数必须在 1 到 7 天之间");
  JsonNode place=coordinates(city);var q=new java.util.HashMap<>(coords(place));
  q.put("daily","weather_code,temperature_2m_max,temperature_2m_min,precipitation_sum,precipitation_probability_max,wind_speed_10m_max");
  q.put("current","temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m");q.put("forecast_days",String.valueOf(days));q.put("timezone","auto");
  var result=json.createObjectNode();result.set("location",place);result.set("forecast",get(weatherUrl,"/v1/forecast",q));return result;
 }
 public JsonNode elevation(String city){JsonNode place=coordinates(city);var result=json.createObjectNode();result.set("location",place);result.set("terrain",get(weatherUrl,"/v1/elevation",coords(place)));return result;}
 public JsonNode airQuality(String city){JsonNode place=coordinates(city);var q=new java.util.HashMap<>(coords(place));q.put("current","us_aqi,pm2_5,pm10");q.put("timezone","auto");var result=json.createObjectNode();result.set("location",place);result.set("air_quality",get(airQualityUrl,"/v1/air-quality",q));return result;}
}
