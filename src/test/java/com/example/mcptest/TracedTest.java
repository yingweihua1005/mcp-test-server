package com.example.mcptest;

import com.example.mcptest.observability.Traced;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import static org.assertj.core.api.Assertions.assertThat;

class TracedTest {
    @Test
    void nestedCallRestoresParentTrace() {
        try (var parent = MDC.putCloseable("traceId", "parent")) {
            try (var child = new Traced("child", "get_order")) {
                assertThat(MDC.get("traceId")).isEqualTo("child");
            }
            assertThat(MDC.get("traceId")).isEqualTo("parent");
        }
    }
}
