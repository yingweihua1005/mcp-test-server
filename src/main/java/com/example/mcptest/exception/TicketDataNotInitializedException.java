package com.example.mcptest.exception;

public class TicketDataNotInitializedException extends IllegalStateException {
    public TicketDataNotInitializedException(Throwable cause) {
        super("工单数据未初始化：当前环境不存在工单表。请先执行 demo-setup/cs_ticket_demo.sql 初始化演示工单数据，"
                + "或直接使用订单类工具（get_order / list_orders）进行演示。", cause);
    }
}
