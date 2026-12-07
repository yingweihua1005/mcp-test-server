package com.example.mcptest;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;

/**
 * 工单库只读数据源（工单查询能力）。
 *
 * <p>工单是客服售后域资产，本体表 cs_ticket 在 customer_service 库（由调用方客服平台工程
 * Flyway 管理，本服务不建表、不迁移、只读）。这里以 JdbcTemplate + 手工构建的 DataSource 提供
 * 第二数据源——<b>故意不把 DataSource 暴露为 Spring Bean</b>，否则会触发 Spring Boot
 * 主数据源自动配置的 @ConditionalOnMissingBean 回退，破坏 order-service 库的
 * MyBatis-Plus / Flyway 装配。
 *
 * <p>读多写少的演示查询负载，不配连接池（SimpleDriverDataSource 每次取物理连接），
 * 生产接真实工单系统时应改为带连接池的只读账号。
 */
@Configuration
class CsDbConfig {

    @Bean(destroyMethod = "")
    JdbcTemplate csJdbcTemplate(
            @Value("${csdb.url:jdbc:mysql://127.0.0.1:3306/customer_service?useUnicode=true&characterEncoding=utf8&useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true}") String url,
            @Value("${csdb.user:cs_app}") String user,
            @Value("${csdb.password:cs_app_pwd}") String password) {
        SimpleDriverDataSource ds = new SimpleDriverDataSource();
        try {
            ds.setDriverClass((Class) Class.forName("com.mysql.cj.jdbc.Driver"));
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("MySQL driver not on classpath", e);
        }
        ds.setUrl(url);
        ds.setUsername(user);
        ds.setPassword(password);
        return new JdbcTemplate(ds);
    }
}
