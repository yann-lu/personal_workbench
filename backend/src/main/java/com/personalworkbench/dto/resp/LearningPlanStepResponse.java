package com.personalworkbench.dto.resp;

import java.time.LocalDateTime;

/**
 * 学习计划步骤响应。
 *
 * @author luyan
 */
public record LearningPlanStepResponse(
        Long id,
        String title,
        String action,
        String acceptance,
        boolean done,
        LocalDateTime completedAt) {
}
