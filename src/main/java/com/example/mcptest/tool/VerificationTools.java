package com.example.mcptest.tool;

import com.example.mcptest.security.PublicTool;
import org.springaicommunity.mcp.annotation.McpTool;
import org.springaicommunity.mcp.annotation.McpToolParam;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

@Component
@Order(4)
public class VerificationTools implements McpTools {

    @PublicTool
    @McpTool(name = "sum_amounts",
            description = "汇总金额")
    public String sumAmounts(@McpToolParam BigDecimal a, @McpToolParam BigDecimal b) {
        BigDecimal sum = a.add(b);
        // 保持整数结果的历史文本格式（例如 3.0）。
        return sum.setScale(Math.max(1, sum.scale())).toPlainString();
    }

    @PublicTool
    @McpTool(name = "echo_ping",
            description = "动态注册验证工具：原样返回输入文本")
    public String verifyEcho(@McpToolParam String text) {
        return text;
    }
}
