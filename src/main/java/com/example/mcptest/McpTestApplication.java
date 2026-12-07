package com.example.mcptest;

import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.server.transport.HttpServletSseServerTransportProvider;
import io.modelcontextprotocol.server.transport.HttpServletStreamableServerTransportProvider;
import io.modelcontextprotocol.spec.McpSchema;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.web.servlet.ServletRegistrationBean;
import org.springframework.context.annotation.Bean;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.fasterxml.jackson.databind.ObjectMapper;

@SpringBootApplication
public class McpTestApplication {
 private static final Logger log=LoggerFactory.getLogger(McpTestApplication.class);
 private static final ObjectMapper json=new ObjectMapper();
 public static void main(String[] args){SpringApplication.run(McpTestApplication.class,args);}
 static void logTiming(String tool,String traceId,String segments,long totalMs){
  log.info("TEST_MCP_TIMING tool={} traceId={} {} total={}ms",tool,traceId,segments,totalMs);
 }
 private static McpSchema.Tool tool(String name,String description,String field,String type){return tool(name,description,Map.of(field,Map.of("type",type)),List.of(field));}
 /** 多属性 schema：callerToken/traceId 声明在 properties（服务端注入需要通过 additionalProperties=false 校验），但不进 required（模型不填）。
  *  traceId 为可选链路追踪参数（P3-8）：调用方注入后服务端写 MDC + 分段计时 + 返回耗时前缀；不传则行为与历史版本完全一致。 */
 private static McpSchema.Tool tool(String name,String description,Map<String,Object> properties,List<String> required){
  Map<String,Object> props=new LinkedHashMap<>(properties);
  props.put("traceId",Map.of("type","string","description","链路追踪 ID，由调用方自动注入，调用方无需提供"));
  return McpSchema.Tool.builder().name(name).description(description).annotations(new McpSchema.ToolAnnotations(null,true,false,true,false,false)).inputSchema(new McpSchema.JsonSchema("object",props,List.copyOf(required),false,null,null)).build();}
 private static McpServer.SingleSessionSyncSpecification server(io.modelcontextprotocol.spec.McpServerTransportProvider transport){return McpServer.sync(transport);}
 private static McpServer.StreamableSyncSpecification server(io.modelcontextprotocol.spec.McpStreamableServerTransportProvider transport){return McpServer.sync(transport);}
 private static McpSchema.CallToolResult worldResult(java.util.function.Supplier<com.fasterxml.jackson.databind.JsonNode> query){
  try{var data=query.get();return McpSchema.CallToolResult.builder().structuredContent(json.convertValue(data,Map.class)).addTextContent(data.toString()).build();}
  catch(Exception e){log.warn("World data tool failed: {}",e.getMessage());return McpSchema.CallToolResult.builder().isError(true).addTextContent(e.getMessage()).build();}
 }
 /** 带 traceId 的世界数据查询：上游 HTTP 分段计时；未传 traceId 时返回内容与 {@link #worldResult} 完全一致。
  *  失败路径也要带计时与 traceId：外层 try-with-resources 的 close 在 catch 之前执行会清掉 MDC，
  *  因此内层再包一层 try-catch，保证异常时 MDC 仍在、错误文本可附加耗时前缀。 */
 private static McpSchema.CallToolResult worldResultTraced(Map<String,Object> args,String toolName,java.util.function.Supplier<com.fasterxml.jackson.databind.JsonNode> query){
  try(Traced t=Traced.start(args,toolName)){
   try{
    long upstreamMs=t.mark();
    var data=query.get();
    upstreamMs=t.mark();
    return McpSchema.CallToolResult.builder().structuredContent(json.convertValue(data,Map.class))
     .addTextContent(t.timingLine("upstream="+upstreamMs+"ms")+data.toString()).build();
   }
   catch(Exception e){
    long upstreamMs=t.mark();
    log.warn("World data tool failed: {} traceId={}",e.getMessage(),t.traceId());
    return McpSchema.CallToolResult.builder().isError(true)
     .addTextContent(t.timingLine("upstream="+upstreamMs+"ms")+e.getMessage()).build();
   }
  }
 }
 /** 无有效调用方身份：拒绝执行且不区分缺令牌/坏令牌，不泄露服务端信息。 */
 private static McpSchema.CallToolResult unauthorized(){return McpSchema.CallToolResult.builder().isError(true).addTextContent("调用方身份校验失败，拒绝查询。请通过正规客服渠道发起请求。").build();}
 private static McpSyncServer build(io.modelcontextprotocol.server.McpServer.SyncSpecification<?> spec,OrderLookupService orders,WorldDataService world,TicketLookupService tickets,String callerSecret){
  return spec.serverInfo("agent-test-tools","1.0.0")
   .tool(tool("get_order","按订单号查询订单详情（商品、金额、收货信息、物流轨迹）。仅能查询当前登录用户名下的订单；示例订单号 ORD-202611-0014。用户询问具体订单时使用本工具。",
     Map.of("orderId",Map.of("type","string","description","订单号，如 ORD-202611-0014"),
            "callerToken",Map.of("type","string","description","调用方身份令牌，由服务端自动注入，调用方无需提供")),
     List.of("orderId")), (exchange,args)->{
     try(Traced t=Traced.start(args,"get_order")){
      long authMs=t.mark();
      Long caller=CallerAuth.verify(String.valueOf(args.getOrDefault("callerToken","")),callerSecret);
      if(caller==null)return unauthorized();
      String orderId=String.valueOf(args.get("orderId"));
      log.info("TEST_MCP_TOOL_CALL get_order orderId={} callerUserId={}",orderId,caller);
      long dbMs=t.mark();
      var order=orders.find(orderId,caller);
      dbMs=t.mark();
      if(order==null)return McpSchema.CallToolResult.builder().isError(true).addTextContent("订单 "+orderId+" 不存在或不属于当前用户，无法查询。请确认订单号属于当前登录账号；用户可发送「查我的订单」查看名下订单。").build();
      try{
       String body=json.writeValueAsString(order);
       String text=t.timingLine("auth="+authMs+"ms db="+dbMs+"ms")+body;
       return McpSchema.CallToolResult.builder().structuredContent(order).addTextContent(text).build();
      }
      catch(Exception e){throw new IllegalStateException("Cannot serialize test order",e);}
     }
   })
   .tool(tool("list_orders","查询当前登录用户名下的订单列表（无需订单号），按下单时间倒序返回订单号、状态、下单时间、金额、收货人。用户说「查我的订单 / 我的订单到哪了」等未提供具体订单号时优先使用本工具。",
     Map.of("callerToken",Map.of("type","string","description","调用方身份令牌，由服务端自动注入，调用方无需提供")),
     List.of()), (exchange,args)->{
     try(Traced t=Traced.start(args,"list_orders")){
      long authMs=t.mark();
      Long caller=CallerAuth.verify(String.valueOf(args.getOrDefault("callerToken","")),callerSecret);
      if(caller==null)return unauthorized();
      long dbMs=t.mark();
      var list=orders.listFor(caller);
      dbMs=t.mark();
      try{
       // MCP structuredContent 规范要求对象：列表包一层 orders 字段，文本侧保持数组原文
       String body=json.writeValueAsString(list);
       String text=t.timingLine("auth="+authMs+"ms db="+dbMs+"ms")+body;
       return McpSchema.CallToolResult.builder().structuredContent(Map.of("orders",list)).addTextContent(text).build();
      }catch(Exception e){throw new IllegalStateException("Cannot serialize order list",e);}
     }
   })
   .tool(tool("get_ticket","查询当前登录用户名下的工单详情（工单号、类型、状态、标题、内容、创建时间）。仅能查询当前登录用户名下的工单；用户提供工单号询问「工单进度/投诉处理得怎么样」时使用本工具。",
     Map.of("ticketNo",Map.of("type","string","description","工单号，如 TKT-20261110-0001"),
            "callerToken",Map.of("type","string","description","调用方身份令牌，由服务端自动注入，调用方无需提供")),
     List.of("ticketNo")), (exchange,args)->{
     try(Traced t=Traced.start(args,"get_ticket")){
      long authMs=t.mark();
      Long caller=CallerAuth.verify(String.valueOf(args.getOrDefault("callerToken","")),callerSecret);
      if(caller==null)return unauthorized();
      String ticketNo=String.valueOf(args.get("ticketNo"));
      log.info("TEST_MCP_TOOL_CALL get_ticket ticketNo={} callerUserId={}",ticketNo,caller);
      long dbMs=t.mark();
      var ticket=tickets.find(ticketNo,caller);
      dbMs=t.mark();
      if(ticket==null)return McpSchema.CallToolResult.builder().isError(true).addTextContent("工单 "+ticketNo+" 不存在或不属于当前用户，无法查询。请确认工单号属于当前登录账号；用户可发送「查我的工单」查看名下工单列表。").build();
      try{
       String body=json.writeValueAsString(ticket);
       String text=t.timingLine("auth="+authMs+"ms db="+dbMs+"ms")+body;
       return McpSchema.CallToolResult.builder().structuredContent(json.convertValue(ticket,Map.class)).addTextContent(text).build();
      }
      catch(Exception e){throw new IllegalStateException("Cannot serialize ticket",e);}
     }
   })
   .tool(tool("list_tickets","查询当前登录用户名下的工单列表（无需工单号），按创建时间倒序返回工单号、类型、状态、标题。用户说「查我的工单 / 我的工单 / 投诉进度怎么样了」等未提供具体工单号时优先使用本工具。",
     Map.of("callerToken",Map.of("type","string","description","调用方身份令牌，由服务端自动注入，调用方无需提供")),
     List.of()), (exchange,args)->{
     try(Traced t=Traced.start(args,"list_tickets")){
      long authMs=t.mark();
      Long caller=CallerAuth.verify(String.valueOf(args.getOrDefault("callerToken","")),callerSecret);
      if(caller==null)return unauthorized();
      long dbMs=t.mark();
      var list=tickets.listFor(caller);
      dbMs=t.mark();
      try{
       // MCP structuredContent 规范要求对象：列表包一层 tickets 字段，文本侧保持数组原文
       String body=json.writeValueAsString(list);
       String text=t.timingLine("auth="+authMs+"ms db="+dbMs+"ms")+body;
       return McpSchema.CallToolResult.builder().structuredContent(Map.of("tickets",json.convertValue(list,List.class))).addTextContent(text).build();
      }
      catch(Exception e){throw new IllegalStateException("Cannot serialize ticket list",e);}
     }
   })
   .tool(tool("find_place","实时查询城市或地区的名称、经纬度、国家和行政区信息；输入城市名称","city","string"),(exchange,args)->worldResultTraced(args,"find_place",()->world.findPlace(String.valueOf(args.get("city")))))
   .tool(tool("get_weather_forecast","查询城市未来 7 天的真实天气预报，含每日温度、降水和风速；输入城市名称","city","string"),(exchange,args)->worldResultTraced(args,"get_weather_forecast",()->world.forecast(String.valueOf(args.get("city")),7)))
   .tool(tool("get_terrain_elevation","查询城市所在地的地形海拔高度，单位米；输入城市名称","city","string"),(exchange,args)->worldResultTraced(args,"get_terrain_elevation",()->world.elevation(String.valueOf(args.get("city")))))
   .tool(tool("get_air_quality","查询城市当前空气质量 AQI、PM2.5、PM10；输入城市名称","city","string"),(exchange,args)->worldResultTraced(args,"get_air_quality",()->world.airQuality(String.valueOf(args.get("city")))))
   .tool(McpSchema.Tool.builder().name("sum_amounts").description("汇总金额").annotations(new McpSchema.ToolAnnotations(null,true,false,true,false,false)).inputSchema(new McpSchema.JsonSchema("object",Map.of("a",Map.of("type","number"),"b",Map.of("type","number"),"traceId",Map.of("type","string","description","链路追踪 ID，由调用方自动注入，调用方无需提供")),List.of("a","b"),false,null,null)).build(), (exchange,args)->McpSchema.CallToolResult.builder().addTextContent(String.valueOf(((Number)args.get("a")).doubleValue()+((Number)args.get("b")).doubleValue())).build())
   .build();
 }
 @Bean HttpServletStreamableServerTransportProvider streamable(){return HttpServletStreamableServerTransportProvider.builder().mcpEndpoint("/mcp").build();}
 @Bean ServletRegistrationBean<HttpServletStreamableServerTransportProvider> streamableServlet(HttpServletStreamableServerTransportProvider transport){return new ServletRegistrationBean<>(transport,"/mcp");}
 @Bean McpSyncServer streamableServer(HttpServletStreamableServerTransportProvider transport,OrderLookupService orders,WorldDataService world,TicketLookupService tickets,@Value("${caller.secret}") String callerSecret){return build(server(transport),orders,world,tickets,callerSecret);}
 @Bean HttpServletSseServerTransportProvider sse(){return HttpServletSseServerTransportProvider.builder().sseEndpoint("/sse").messageEndpoint("/message").build();}
 @Bean ServletRegistrationBean<HttpServletSseServerTransportProvider> sseServlet(HttpServletSseServerTransportProvider transport){return new ServletRegistrationBean<>(transport,"/sse","/message");}
 @Bean McpSyncServer sseServer(HttpServletSseServerTransportProvider transport,OrderLookupService orders,WorldDataService world,TicketLookupService tickets,@Value("${caller.secret}") String callerSecret){return build(server(transport),orders,world,tickets,callerSecret);}
}
