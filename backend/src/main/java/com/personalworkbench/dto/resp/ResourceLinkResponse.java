package com.personalworkbench.dto.resp;

import java.time.LocalDateTime;

/**
 * @author luyan
 * @classname ResourceLinkResponse
 * @description 云端资源响应：url 字段保存链接或通用文本内容
 * @since 2026-12-19
 */
public record ResourceLinkResponse(Long id, String name, String url, String description,
                                   String category, String tags, Long projectId,
                                   LocalDateTime createdAt, LocalDateTime updatedAt) {
}
