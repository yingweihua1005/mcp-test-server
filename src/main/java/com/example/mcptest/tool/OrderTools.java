package com.example.mcptest.tool;

import com.example.mcptest.dto.OrderSummary;
import com.example.mcptest.dto.OrderView;
import com.example.mcptest.exception.BusinessException;
import com.example.mcptest.security.CallerContext;
import com.example.mcptest.service.OrderService;
import jakarta.annotation.Resource;
import org.springaicommunity.mcp.annotation.McpTool;
import org.springaicommunity.mcp.annotation.McpToolParam;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@Order(1)
public class OrderTools implements McpTools {

    @Resource
    private OrderService orderService;

    @McpTool(name = "get_order",
            description = "按订单号查询订单详情（商品、金额、收货信息、物流轨迹）。仅能查询当前登录用户名下的订单；示例订单号 ORD-202611-0014。用户询问具体订单时使用本工具。")
    public OrderView getOrder(@McpToolParam(description = "订单号，如 ORD-202611-0014") String orderId) {
        return orderService.find(orderId, CallerContext.getUserId())
                .orElseThrow(() -> new BusinessException("订单 " + orderId + " 不存在或不属于当前用户，无法查询。"
                        + "请确认订单号属于当前登录账号；用户可发送「查我的订单」查看名下订单。"));
    }

    @McpTool(name = "list_orders",
            description = "查询当前登录用户名下的订单列表（无需订单号），按下单时间倒序返回订单号、状态、下单时间、金额、收货人。用户说「查我的订单 / 我的订单到哪了」等未提供具体订单号时优先使用本工具。")
    public List<OrderSummary> listOrders() {
        return orderService.listFor(CallerContext.getUserId());
    }
}
