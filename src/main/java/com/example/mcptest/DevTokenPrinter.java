package com.example.mcptest;

/**
 * 演示用 callerToken 签发入口（本地命令行工具，<b>不是</b> HTTP 端点）。
 *
 * <p><b>为什么需要它</b>：业务工具（get_order / list_orders / get_ticket / list_tickets）都要求
 * 调用方携带 {@code callerToken = userId:HMAC-SHA256(userId, secret)}，且身份必须由服务端注入、
 * 不允许模型伪造（见 {@link CallerAuth}）。签发逻辑此前只有 {@link CallerAuth#sign}，
 * 而它在本工程内没有任何调用点 —— 意味着拿到仓库的人无法自行造出合法令牌，
 * 4 个业务工具会全部返回「调用方身份校验失败」，演示直接卡死。本类就是补这个缺口。
 *
 * <p><b>安全边界</b>（刻意为之，不要改成端点）：
 * <ul>
 *   <li>只提供 {@code main} 方法，<b>不注册 Spring Bean、不暴露任何 HTTP 路由</b>，
 *       线上跑起来它不存在，攻击面为零；</li>
 *   <li>密钥从环境变量读取，<b>不落命令行参数</b>（参数会进 shell history 与进程列表）；</li>
 *   <li>本类与 {@code CallerAuth} 同包，因此可以调用包级私有的 {@code sign}，
 *       无需为了复用而把签名方法放宽成 public。</li>
 * </ul>
 *
 * <p><b>用法</b>：
 * <pre>
 * # 用与调用方一致的密钥签发（变量名取你实际用的那个）
 * CALLER_SECRET='dev-shared-secret-change-me' \
 *   java -cp target/classes com.example.mcptest.DevTokenPrinter 6
 *
 * # 不带参数则打印全部演示账号的令牌
 * CALLER_SECRET='dev-shared-secret-change-me' \
 *   java -cp target/classes com.example.mcptest.DevTokenPrinter
 * </pre>
 *
 * <p><b>密钥变量名说明</b>：本服务读 {@code CALLER_SECRET}；调用方工程可能使用
 * {@code AICS_MCP_CALLER_SECRET} 或 {@code CS_MCP_CALLER_SECRET}。
 * 三者只是变量名不同，<b>值必须完全一致</b>，否则签名对不上、令牌被拒。
 */
public final class DevTokenPrinter {

    /**
     * 演示账号与订单/工单归属对照。
     *
     * <p>取值与 V3/V4 订单归属绑定、demo-setup/cs_ticket_demo.sql 工单种子保持一致，
     * 改这里等于改演示数据口径，三处需同步。
     */
    private static final long[] DEMO_USER_IDS = {2L, 6L, 7L};

    /** 演示账号说明，便于演示者对照该用哪个 userId 查哪些订单。 */
    private static final String[] DEMO_LABELS = {
            "test-user  张先生/李女士/赵先生  订单 A100、B739 等；工单 TKT-20261116-0007 起",
            "cs_demo    陈女士                 订单 ORD-202611-0014；工单 TKT-20261110-0001 起",
            "wsf_demo2  王先生                 订单 C846（越权对照账号）；工单 TKT-20261113-0004 起"
    };

    /** 兼容读取的环境变量名，按优先级排列；值必须与调用方侧完全一致。 */
    private static final String[] SECRET_ENV_KEYS = {
            "CALLER_SECRET", "AICS_MCP_CALLER_SECRET", "CS_MCP_CALLER_SECRET"
    };

    /** 本服务配置里的占位默认值；用它签发的令牌不具备任何保密性。 */
    private static final String DEFAULT_SECRET = "dev-shared-secret-change-me";

    private DevTokenPrinter() {
    }

    /**
     * 命令行入口：打印演示账号的合法 callerToken。
     *
     * <p>在本地终端手工执行，用于演示前准备令牌；不参与服务启动流程。
     *
     * @param args 可选的 userId 列表；为空时打印全部演示账号
     */
    public static void main(String[] args) {
        String secret = resolveSecret();
        // 用占位默认密钥时给出醒目告警：公开仓库里该值等于公开，仅可用于本地演示
        if (DEFAULT_SECRET.equals(secret)) {
            System.err.println("[警告] 当前使用仓库内置的占位密钥 " + DEFAULT_SECRET + "，"
                    + "该值已随源码公开，仅可用于本地演示；对外提供服务前必须换成强随机值。");
        }

        long[] userIds = args.length == 0 ? DEMO_USER_IDS : parseUserIds(args);
        System.out.println("# callerToken 格式：userId:HMAC-SHA256(userId, secret)");
        System.out.println("# 密钥来源环境变量：" + secretEnvKeyUsed() + "（调用方侧变量名可以不同，值必须一致）");
        System.out.println();
        for (long userId : userIds) {
            System.out.println("userId=" + userId);
            System.out.println("  callerToken=" + CallerAuth.sign(userId, secret));
            System.out.println("  说明=" + labelOf(userId));
            System.out.println();
        }
        System.out.println("# 注入方式：把 callerToken 作为工具入参传给 MCP 工具（由调用方服务端注入，模型不可自行填写）。");
    }

    /**
     * 按优先级从环境变量读取签名密钥。
     *
     * <p>支持多个变量名是为了兼容不同调用方工程的命名习惯（本服务 CALLER_SECRET、
     * 调用方可能用 AICS_MCP_CALLER_SECRET 或 CS_MCP_CALLER_SECRET），
     * 避免演示者因变量名不一致误判为「服务有问题」。
     *
     * @return 签名密钥；未设置任何变量时回落到占位默认值
     */
    private static String resolveSecret() {
        for (String key : SECRET_ENV_KEYS) {
            String value = System.getenv(key);
            // 空白字符串视为未设置，避免用空密钥签出无效令牌
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return DEFAULT_SECRET;
    }

    /**
     * 返回实际命中的环境变量名，用于在输出里提示演示者。
     *
     * @return 命中的变量名；都没设置时返回 {@code <未设置，回落占位默认值>}
     */
    private static String secretEnvKeyUsed() {
        for (String key : SECRET_ENV_KEYS) {
            String value = System.getenv(key);
            if (value != null && !value.isBlank()) {
                return key;
            }
        }
        return "<未设置，回落占位默认值>";
    }

    /**
     * 解析命令行传入的 userId。
     *
     * @param args 命令行参数
     * @return 解析后的 userId 数组
     * @throws IllegalArgumentException 任一参数不是合法数字时抛出，避免静默签出错误身份的令牌
     */
    private static long[] parseUserIds(String[] args) {
        long[] ids = new long[args.length];
        for (int i = 0; i < args.length; i++) {
            try {
                ids[i] = Long.parseLong(args[i].trim());
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("userId 必须是数字，非法参数：" + args[i], e);
            }
        }
        return ids;
    }

    /**
     * 取演示账号的说明文字。
     *
     * @param userId 用户 ID
     * @return 说明文字；非内置演示账号时返回通用提示
     */
    private static String labelOf(long userId) {
        for (int i = 0; i < DEMO_USER_IDS.length; i++) {
            if (DEMO_USER_IDS[i] == userId) {
                return DEMO_LABELS[i];
            }
        }
        return "非内置演示账号（该 userId 名下无演示订单/工单，查询会返回不存在）";
    }
}
