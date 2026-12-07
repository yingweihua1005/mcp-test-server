package com.example.mcptest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.core.PriorityOrdered;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.UnknownHostException;

/**
 * 启动自检：拦截「占位密钥 + 对外绑定」这一危险组合。
 *
 * <p><b>为什么需要</b>：{@code caller.secret} 的默认值 {@code dev-shared-secret-change-me}
 * 硬编码在 {@code application.yml} 里，随源码公开。业务工具的身份完全依赖
 * {@code callerToken = userId:HMAC-SHA256(userId, secret)}，密钥一旦公开，
 * 任何人都能伪造任意 userId 的令牌，订单/工单的归属过滤（V3/V4 修复的 IDOR 漏洞）
 * 当场失效。只要服务还绑在 127.0.0.1，风险限于本机；一旦改成对外绑定，
 * 就等于把越权读取接口暴露出去。
 *
 * <p><b>策略</b>：
 * <ul>
 *   <li>占位密钥 + 仅本机绑定 → 放行，打 WARN（本地演示的正常形态，不影响使用）；</li>
 *   <li>占位密钥 + 对外绑定 → <b>启动失败</b>，拒绝提供服务；</li>
 *   <li>非占位密钥 → 放行，不打扰。</li>
 * </ul>
 *
 * <p><b>为什么用 BeanFactoryPostProcessor</b>（踩过的坑，勿改回）：
 * <ul>
 *   <li>{@code @PostConstruct} / 普通 Bean：实测 {@code flywayInitializer} 的创建早于它们，
 *       数据库连不上时应用在自检运行前就已退出，自检形同虚设；</li>
 *   <li>{@code ApplicationReadyEvent}：更晚，且端口已开始监听，等于先敞口再检查；</li>
 *   <li>本类在 BeanDefinition 注册完、任何普通 Bean 实例化<b>之前</b>运行，
 *       危险配置永远优先于启动成功被发现。</li>
 * </ul>
 *
 * <p>只做启动期一次性检查，不参与请求链路，不影响工具调用性能。
 */
@Component
class StartupSafetyCheck implements BeanFactoryPostProcessor, PriorityOrdered {

    private static final Logger log = LoggerFactory.getLogger(StartupSafetyCheck.class);

    /** application.yml 中的占位默认密钥，公开仓库里等于公开。 */
    private static final String PLACEHOLDER_SECRET = "dev-shared-secret-change-me";

    /** 本机回环地址白名单：绑定这些地址时不对外提供服务。 */
    private static final String[] LOOPBACK_HOSTS = {"127.0.0.1", "::1", "localhost", "0:0:0:0:0:0:0:1"};

    /** 配置项名：调用方令牌签名密钥。 */
    private static final String PROP_CALLER_SECRET = "caller.secret";

    /** 配置项名：服务绑定地址。 */
    private static final String PROP_BIND_ADDRESS = "server.address";

    /**
     * 在 Bean 实例化前执行自检。
     *
     * <p>注意：BeanFactoryPostProcessor 处于 Spring 生命周期极早期，
     * {@code @Value} 注入尚未可用，因此必须通过 {@code Environment} 直接读配置
     * （{@code getProperty} 会自行解析 {@code ${ENV:default}} 占位符）。
     *
     * @param beanFactory Bean 工厂，本方法不使用，仅为实现接口所需
     * @throws BeansException 父接口约定异常，本实现不主动抛出
     * @throws IllegalStateException 使用占位密钥且绑定对外地址时抛出，阻止服务启动
     */
    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) throws BeansException {
        Environment env = beanFactory.getBean(Environment.class);

        // Environment.getProperty 会解析 ${CALLER_SECRET:默认值} 形式，与 @Value 语义一致
        String callerSecret = env.getProperty(PROP_CALLER_SECRET, PLACEHOLDER_SECRET);
        // 非占位密钥说明使用者已自行配置，无需检查
        if (!PLACEHOLDER_SECRET.equals(callerSecret)) {
            return;
        }

        String bindAddress = env.getProperty(PROP_BIND_ADDRESS, "127.0.0.1");
        if (isLoopback(bindAddress)) {
            // 本机演示的正常形态：提示但不阻断，避免影响开箱体验
            log.warn("当前使用仓库内置占位密钥 {}，服务仅绑定本机 {}，仅可用于本地演示；"
                            + "对外提供服务前必须通过 CALLER_SECRET 环境变量替换为强随机值。",
                    PLACEHOLDER_SECRET, bindAddress);
            return;
        }

        // 占位密钥 + 对外绑定 = 任何人可伪造任意用户身份读取订单与工单，必须拦停
        throw new IllegalStateException(
                "安全检查失败：caller.secret 仍为仓库内置占位值 " + PLACEHOLDER_SECRET
                        + "，同时服务绑定对外地址 " + bindAddress + "。"
                        + "该密钥已随源码公开，会导致任意用户身份可被伪造、订单与工单归属过滤失效。"
                        + "请设置环境变量 CALLER_SECRET 为强随机值（并与调用方侧密钥保持一致）后重启；"
                        + "若仅为本地演示，请将 ORDER_MCP_BIND_ADDRESS 保持为 127.0.0.1。");
    }

    /**
     * 让本自检在所有 BeanFactoryPostProcessor 中最先执行。
     *
     * <p>返回最高优先级，确保危险配置在 Flyway 建表、连接池初始化等任何副作用之前被拦下，
     * 避免「已经连了数据库才报错」的资源浪费与日志噪音。
     *
     * @return 优先级数值，越小越先执行
     */
    @Override
    public int getOrder() {
        return PriorityOrdered.HIGHEST_PRECEDENCE;
    }

    /**
     * 判断绑定地址是否仅本机可达。
     *
     * @param address 配置的绑定地址
     * @return true 表示仅本机可访问（回环地址）
     */
    private static boolean isLoopback(String address) {
        // 先按字面量匹配常见回环写法，避免对 localhost 做 DNS 解析带来的不确定性
        for (String loopback : LOOPBACK_HOSTS) {
            if (loopback.equalsIgnoreCase(address)) {
                return true;
            }
        }
        // 兜底判断：0.0.0.0 / :: 这类通配地址会被解析为非回环地址，正确落到 false
        try {
            return InetAddress.getByName(address).isLoopbackAddress();
        } catch (UnknownHostException e) {
            // 解析不了就无法证明安全，按「对外」处理，交由上层拦停
            return false;
        }
    }
}
