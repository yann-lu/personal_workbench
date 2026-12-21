package com.personalworkbench.dto.resp;

import java.time.LocalDateTime;

/**
 * 创建令牌时返回明文（仅此一次）。
 */
public record AiTokenCreatedResponse(Long id, String name, String token, String tokenPrefix,
                                     LocalDateTime createdAt) {
}