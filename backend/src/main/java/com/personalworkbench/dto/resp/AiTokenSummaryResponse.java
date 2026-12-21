package com.personalworkbench.dto.resp;

import java.time.LocalDateTime;

public record AiTokenSummaryResponse(Long id, String name, String tokenPrefix, LocalDateTime createdAt,
                                     LocalDateTime revokedAt, LocalDateTime lastUsedAt) {
}