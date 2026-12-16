package com.example.mcptest.bootstrap;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class StartupSafetyCheckTest {
    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(StartupSafetyCheck.class)
            .withPropertyValues("caller.secret=dev-shared-secret-change-me");

    @ParameterizedTest
    @ValueSource(strings = {"", "0.0.0.0", "::"})
    void rejectPublicOrUnspecifiedBindWithPlaceholder(String address) {
        context.withPropertyValues("server.address=" + address)
                .run(ctx -> assertThat(ctx.getStartupFailure()).hasMessageContaining("CALLER_SECRET"));
    }

    @Test
    void rejectBlankSecret() {
        context.withPropertyValues("caller.secret=", "server.address=127.0.0.1")
                .run(ctx -> assertThat(ctx.getStartupFailure()).hasMessageContaining("CALLER_SECRET"));
    }

    @Test
    void allowLocalDemoOrConfiguredSecret() {
        context.withPropertyValues("server.address=::1").run(ctx -> assertThat(ctx).hasNotFailed());
        context.withPropertyValues("server.address=0.0.0.0", "caller.secret=test-secret")
                .run(ctx -> assertThat(ctx).hasNotFailed());
    }
}
