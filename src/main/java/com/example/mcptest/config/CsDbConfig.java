package com.example.mcptest.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

@Configuration(proxyBeanMethods = false)
public class CsDbConfig {
    // 工单库只供显式指定的查询使用，默认 JdbcClient、事务和 Flyway 仍指向订单库。
    @Bean(defaultCandidate = false)
    JdbcClient ticketDb(@Value("${csdb.url}") String url, @Value("${csdb.user}") String user,
                        @Value("${csdb.password}") String password) {
        return JdbcClient.create(new DriverManagerDataSource(url, user, password));
    }
}
