package com.example.mcptest.tool;

import com.example.mcptest.dto.TicketView;
import com.example.mcptest.exception.BusinessException;
import com.example.mcptest.security.CallerContext;
import com.example.mcptest.service.TicketService;
import jakarta.annotation.Resource;
import org.springaicommunity.mcp.annotation.McpTool;
import org.springaicommunity.mcp.annotation.McpToolParam;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@Order(2)
public class TicketTools implements McpTools {

    @Resource
    private TicketService ticketService;

    @McpTool(name = "get_ticket",
            description = "查询当前登录用户名下的工单详情（工单号、类型、状态、标题、内容、创建时间）。仅能查询当前登录用户名下的工单；用户提供工单号询问「工单进度/投诉处理得怎么样」时使用本工具。")
    public TicketView getTicket(@McpToolParam(description = "工单号，如 TKT-20261110-0001") String ticketNo) {
        return ticketService.find(ticketNo, CallerContext.getUserId())
                .orElseThrow(() -> new BusinessException("工单 " + ticketNo + " 不存在或不属于当前用户，无法查询。"
                        + "请确认工单号属于当前登录账号；用户可发送「查我的工单」查看名下工单列表。"));
    }

    @McpTool(name = "list_tickets",
            description = "查询当前登录用户名下的工单列表（无需工单号），按创建时间倒序返回工单号、类型、状态、标题。用户说「查我的工单 / 我的工单 / 投诉进度怎么样了」等未提供具体工单号时优先使用本工具。")
    public List<TicketView> listTickets() {
        return ticketService.listFor(CallerContext.getUserId());
    }
}
