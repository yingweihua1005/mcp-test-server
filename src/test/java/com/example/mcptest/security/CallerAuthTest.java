package com.example.mcptest.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.*;

class CallerAuthTest {
    private static final String SECRET = "unit-test-secret";
    private static final String TOKEN = "6:a2ba4af756cf0a3a7ac8ea59c8521b307d177bc498b776d33ead3882a9d967ee";

    private final CallerAuth auth = new CallerAuth(SECRET);

    @Test
    void matchesTheCallerHmacFormat() {
        assertThat(DevTokenPrinter.sign(6L, SECRET)).isEqualTo(TOKEN);
        assertThat(auth.verify(TOKEN)).isEqualTo(6L);
    }

    @Test
    void rejectWrongSecretAndChangedIdentity() {
        assertThat(new CallerAuth("other-secret").verify(TOKEN)).isNull();
        assertThat(auth.verify("7" + TOKEN.substring(1))).isNull();
        assertThat(auth.verify("abc" + TOKEN.substring(1))).isNull();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  ", "noseparator", ":abcdef", "6:", "abc:1234", "6:deadbeef"})
    void malformedTokenIsRejected(String token) {
        assertThat(auth.verify(token)).isNull();
    }

    @Test
    void printerUsesTheServerSecretBeforeClientFallbacks() throws Exception {
        var process = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", System.getProperty("java.class.path"), DevTokenPrinter.class.getName(), "6");
        process.environment().put("CALLER_SECRET", SECRET);
        process.environment().put("AICS_MCP_CALLER_SECRET", "wrong-secret");
        var cli = process.start();
        String output = new String(cli.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertThat(cli.waitFor()).isZero();
        assertThat(output).contains("callerToken=" + TOKEN).doesNotContain(SECRET);
    }

    @Test
    void printerRejectsNonNumericUserId() {
        assertThatIllegalArgumentException().isThrownBy(() -> DevTokenPrinter.main(new String[]{"not-a-number"}));
    }
}
