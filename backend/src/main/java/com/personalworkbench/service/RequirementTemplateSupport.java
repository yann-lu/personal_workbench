package com.personalworkbench.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 需求任务正文 Markdown 模板：与网页创建/AI 写入共用同一章节结构。
 */
public final class RequirementTemplateSupport {
    private static final Pattern SECTION = Pattern.compile("(?m)^##\\s+([^\\n]+)\\s*\\n([\\s\\S]*?)(?=\\n##\\s+|\\z)");

    private RequirementTemplateSupport() {
    }

    public record Sections(String background, String goal, String acceptance, String nextStep, String relatedDocs) {
    }

    public static String buildMarkdown(String background, String goal, String acceptance, String nextStep,
            String relatedDocs) {
        return "## 背景\n" + blank(background)
                + "\n\n## 目标\n" + blank(goal)
                + "\n\n## 验收条件\n" + blank(acceptance)
                + "\n\n## 下一步\n" + blank(nextStep)
                + "\n\n## 关联文档\n" + blank(relatedDocs);
    }

    public static Sections parse(String markdown) {
        if (markdown == null || markdown.isBlank()) {
            return new Sections("", "", "", "", "");
        }
        Map<String, String> map = new LinkedHashMap<>();
        Matcher m = SECTION.matcher(markdown.trim());
        while (m.find()) {
            map.put(m.group(1).trim(), m.group(2).trim());
        }
        return new Sections(map.getOrDefault("背景", ""), map.getOrDefault("目标", ""),
                map.getOrDefault("验收条件", ""), map.getOrDefault("下一步", ""),
                map.getOrDefault("关联文档", ""));
    }

    public static String fingerprint(long projectId, String title, String externalUrlNorm) {
        String payload = projectId + "\0" + norm(title) + "\0" + (externalUrlNorm == null ? "" : externalUrlNorm);
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 不可用", ex);
        }
    }

    public static String normalizeExternalUrl(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        String trimmed = url.trim();
        try {
            java.net.URI uri = java.net.URI.create(trimmed);
            String scheme = uri.getScheme();
            if (scheme == null || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))
                    || uri.getHost() == null) {
                return trimmed.toLowerCase();
            }
            String path = uri.getPath() == null ? "" : uri.getPath().replaceAll("/+$", "");
            int port = uri.getPort();
            String portPart = port > 0 ? ":" + port : "";
            return scheme.toLowerCase() + "://" + uri.getHost().toLowerCase() + portPart + path
                    + (uri.getQuery() != null ? "?" + uri.getQuery() : "");
        } catch (IllegalArgumentException ex) {
            return trimmed.toLowerCase();
        }
    }

    private static String blank(String value) {
        return value == null ? "" : value.trim();
    }

    private static String norm(String value) {
        return value == null ? "" : value.trim();
    }
}