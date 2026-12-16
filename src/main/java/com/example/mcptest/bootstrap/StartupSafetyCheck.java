package com.example.mcptest.bootstrap;

import com.example.mcptest.security.CallerAuth;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.core.PriorityOrdered;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.UnknownHostException;

/** 在 Flyway、连接池和 Web 服务初始化前检查演示密钥的使用范围。 */
@Component
class StartupSafetyCheck implements BeanFactoryPostProcessor, PriorityOrdered {
    @Override
    public int getOrder() {
        return HIGHEST_PRECEDENCE;
    }

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beans) {
        var env = beans.getBean(Environment.class);
        String secret = env.getProperty("caller.secret", CallerAuth.DEMO_SECRET);
        if (secret.isBlank()) {
            throw new IllegalStateException("CALLER_SECRET 不能为空");
        }
        if (!CallerAuth.DEMO_SECRET.equals(secret)) {
            return;
        }
        String address = env.getProperty("server.address", "");
        if (!isLoopback(address)) {
            throw new IllegalStateException("对外监听前必须设置 CALLER_SECRET，或将 ORDER_MCP_BIND_ADDRESS 设为 127.0.0.1");
        }
        LoggerFactory.getLogger(getClass()).warn("当前使用公开的演示密钥，仅限本机演示，绑定地址 {}", address);
    }

    private static boolean isLoopback(String address) {
        try {
            return !address.isBlank() && InetAddress.getByName(address).isLoopbackAddress();
        } catch (UnknownHostException e) {
            return false;
        }
    }
}
