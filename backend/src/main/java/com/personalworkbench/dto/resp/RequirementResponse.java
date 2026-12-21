package com.personalworkbench.dto.resp;

import java.time.LocalDateTime;

/**
 * @author luyan
 * @classname RequirementResponse
 * @description 需求任务卡片响应
 * @since 2026-12-19
 */
public record RequirementResponse(Long taskId, Long projectId, String projectName, String title, String nextStep,
                                  String externalUrl, String localRef, String statusOptionId, String statusName,
                                  LocalDateTime updatedAt) {
}
