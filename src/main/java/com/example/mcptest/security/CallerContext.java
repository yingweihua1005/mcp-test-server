package com.example.mcptest.security;

/** 仅在一次同步 MCP 调用内保存已验签的用户 ID。 */
public final class CallerContext implements AutoCloseable {
    private static final ThreadLocal<Long> USER_ID = new ThreadLocal<>();
    private final Long previous = USER_ID.get();

    public CallerContext(Long userId) {
        USER_ID.set(userId);
    }

    public static long getUserId() {
        Long userId = USER_ID.get();
        if (userId == null) {
            throw new IllegalStateException("当前调用没有已验证的用户身份");
        }
        return userId;
    }

    @Override
    public void close() {
        if (previous == null) {
            USER_ID.remove();
        } else {
            USER_ID.set(previous);
        }
    }
}
