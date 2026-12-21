package com.personalworkbench.common;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * 当前请求的 wb_ 令牌权限；null/空 scopes 表示兼容旧令牌（issues + requirements 全量）。
 */
public final class ApiTokenContext {
    private static final ThreadLocal<Set<String>> SCOPES = new ThreadLocal<>();

    private ApiTokenContext() {
    }

    public static void setScopes(String raw) {
        if (raw == null || raw.isBlank()) {
            SCOPES.set(null);
            return;
        }
        Set<String> scopes = new HashSet<>();
        for (String part : raw.split(",")) {
            String s = part.trim();
            if (!s.isEmpty()) {
                scopes.add(s);
            }
        }
        SCOPES.set(scopes.isEmpty() ? null : Collections.unmodifiableSet(scopes));
    }

    public static boolean hasScope(String scope) {
        Set<String> scopes = SCOPES.get();
        return scopes == null || scopes.contains(scope);
    }

    public static void clear() {
        SCOPES.remove();
    }
}