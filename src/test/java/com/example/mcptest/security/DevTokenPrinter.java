package com.example.mcptest.security;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** 本地演示用命令行入口，不注册为 Spring Bean。 */
public final class DevTokenPrinter {
    private static final Map<Long, String> ACCOUNTS = Map.of(
            2L, "test-user  张先生/李女士/赵先生  订单 A100、B739 等；工单 TKT-20261116-0007 起",
            6L, "cs_demo    陈女士  订单 ORD-202611-0014；工单 TKT-20261110-0001 起",
            7L, "wsf_demo2  王先生  订单 C846（越权对照账号）；工单 TKT-20261113-0004 起");

    private DevTokenPrinter() {}

    public static String sign(long userId, String secret) {
        return userId + ":" + CallerAuth.hmac(Long.toString(userId), secret);
    }

    public static void main(String[] args) {
        var ids = args.length == 0 ? ACCOUNTS.keySet().stream().sorted().toList()
                : Arrays.stream(args).map(String::trim).map(Long::valueOf).toList();
        String secret = CallerAuth.DEMO_SECRET;
        String source = "本地演示默认值";
        for (String key : List.of("CALLER_SECRET", "AICS_MCP_CALLER_SECRET", "CS_MCP_CALLER_SECRET")) {
            String value = System.getenv(key);
            if (value != null && !value.isBlank()) {
                secret = value;
                source = key;
                break;
            }
        }
        if (CallerAuth.DEMO_SECRET.equals(secret)) {
            System.err.println("[警告] 当前使用公开的演示密钥，仅限本机演示。");
        }
        System.out.println("# 密钥来源：" + source);
        for (long id : ids) {
            System.out.printf("userId=%d%n  callerToken=%s%n  说明=%s%n%n",
                    id, sign(id, secret), ACCOUNTS.getOrDefault(id, "非内置演示账号"));
        }
    }
}
