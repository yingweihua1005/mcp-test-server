package com.example.mcptest.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;

import static java.nio.charset.StandardCharsets.UTF_8;

@Component
public final class CallerAuth {
    public static final String TOKEN_DESCRIPTION = "调用方身份令牌，由服务端自动注入，调用方无需提供";
    public static final String DEMO_SECRET = "dev-shared-secret-change-me";

    private final String secret;

    public CallerAuth(@Value("${caller.secret}") String secret) {
        this.secret = secret;
    }

    /** 只从已验证的 userId:hexSignature 中提取用户身份。 */
    public Long verify(String token) {
        if (token == null) {
            return null;
        }
        int separator = token.indexOf(':');
        if (separator < 1 || token.length() - separator - 1 != 64) {
            return null;
        }
        String id = token.substring(0, separator);
        try {
            long userId = Long.parseLong(id);
            byte[] expected = hmac(id, secret).getBytes(UTF_8);
            byte[] actual = token.substring(separator + 1).getBytes(UTF_8);
            return MessageDigest.isEqual(expected, actual) ? userId : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static String hmac(String id, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(UTF_8), mac.getAlgorithm()));
            return HexFormat.of().formatHex(mac.doFinal(id.getBytes(UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC unavailable", e);
        }
    }
}
