package com.personalworkbench.dto.resp;

import java.time.LocalDateTime;

/**
 * @author luyan
 * @classname SearchHitResponse
 * @description 云端结构化数据搜索结果
 * @since 2026-12-19
 */
public record SearchHitResponse(String source, Long id, String title, String context,
                                String excerpt, LocalDateTime updatedAt, Long projectId) {
}
