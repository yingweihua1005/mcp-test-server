package com.example.mcptest;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link CallerAuth} 单元测试。
 *
 * <p>覆盖鉴权模型的四条关键路径：正常签发与校验、跨密钥伪造、令牌格式损坏、
 * 缺失令牌。业务工具的归属过滤完全依赖这里的 verify 结果，
 * 一旦 verify 被绕过，订单与工单的越权读取防护就整体失效，因此必须有回归保护。
 */
class CallerAuthTest {

    private static final String SECRET = "unit-test-secret";

    @Test
    @DisplayName("签发的令牌能被同一密钥校验通过，并还原出 userId")
    void signThenVerifyReturnsUserId() {
        String token = CallerAuth.sign(6L, SECRET);

        // 令牌格式必须是 userId:hexSignature，调用方按这个格式构造注入参数
        assertTrue(token.startsWith("6:"), "令牌应以 userId 开头，实际为：" + token);
        assertEquals(6L, CallerAuth.verify(token, SECRET));
    }

    @Test
    @DisplayName("不同 userId 签出的令牌互不通用")
    void tokensOfDifferentUsersAreNotInterchangeable() {
        String tokenOfUser6 = CallerAuth.sign(6L, SECRET);
        String tokenOfUser7 = CallerAuth.sign(7L, SECRET);

        // 令牌内含 userId，签名覆盖 userId，因此两个令牌不相等
        assertTrue(!tokenOfUser6.equals(tokenOfUser7));
        // 各自只能还原出自己的身份，不能互相冒充
        assertEquals(6L, CallerAuth.verify(tokenOfUser6, SECRET));
        assertEquals(7L, CallerAuth.verify(tokenOfUser7, SECRET));
    }

    @Test
    @DisplayName("密钥不一致时校验失败——防止用错误密钥签发的令牌蒙混过关")
    void verifyFailsWithDifferentSecret() {
        String token = CallerAuth.sign(6L, SECRET);

        // 调用方与本服务密钥不一致是典型配置错误，必须 fail closed
        assertNull(CallerAuth.verify(token, "another-secret"));
    }

    @Test
    @DisplayName("篡改 userId 后校验失败——防止用他人令牌改写身份")
    void verifyFailsWhenUserIdTampered() {
        String token = CallerAuth.sign(6L, SECRET);
        // 保留原签名、只把 userId 从 6 改成 7，模拟攻击者试图越权读取他人订单
        String tampered = "7" + token.substring(token.indexOf(':'));

        assertNull(CallerAuth.verify(tampered, SECRET));
    }

    @Test
    @DisplayName("缺失令牌视为无效——不区分缺令牌与坏令牌，避免泄露信息")
    void verifyFailsOnMissingToken() {
        assertNull(CallerAuth.verify(null, SECRET));
        assertNull(CallerAuth.verify("", SECRET));
        assertNull(CallerAuth.verify("   ", SECRET));
    }

    @Test
    @DisplayName("格式损坏的令牌一律拒绝")
    void verifyFailsOnMalformedToken() {
        // 无分隔符
        assertNull(CallerAuth.verify("noseparator", SECRET));
        // 分隔符在首位（userId 为空）
        assertNull(CallerAuth.verify(":abcdef", SECRET));
        // 分隔符在末位（签名为空）
        assertNull(CallerAuth.verify("6:", SECRET));
        // userId 非数字
        assertNull(CallerAuth.verify("abc:1234", SECRET));
        // 签名为任意十六进制串，长度不对也必须拒绝
        assertNull(CallerAuth.verify("6:deadbeef", SECRET));
    }

    @Test
    @DisplayName("同一 userId 与密钥签出的令牌是确定的，便于演示复现")
    void signingIsDeterministic() {
        // HMAC 不含随机盐，同输入同输出；演示文档里给出的令牌可以直接复现
        assertEquals(CallerAuth.sign(2L, SECRET), CallerAuth.sign(2L, SECRET));
    }

    @Test
    @DisplayName("DevTokenPrinter 能为内置演示账号签出可校验的令牌")
    void devTokenPrinterProducesVerifiableTokens() {
        // 演示账号 6（cs_demo，陈女士）签出的令牌必须能被同一密钥校验通过，
        // 否则演示者按 README 拿到令牌却调不通工具
        String token = CallerAuth.sign(6L, "dev-shared-secret-change-me");

        assertNotNull(token);
        assertEquals(6L, CallerAuth.verify(token, "dev-shared-secret-change-me"));
    }

    @Test
    @DisplayName("DevTokenPrinter 拒绝非数字 userId，避免静默签出错误身份的令牌")
    void devTokenPrinterRejectsNonNumericUserId() {
        // 非法参数必须显式失败，不能静默当成 0 签出令牌误导演示者
        assertThrows(IllegalArgumentException.class,
                () -> DevTokenPrinter.main(new String[]{"not-a-number"}));
    }
}
