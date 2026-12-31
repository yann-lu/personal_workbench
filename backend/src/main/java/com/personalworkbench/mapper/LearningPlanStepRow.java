package com.personalworkbench.mapper;

import java.time.LocalDateTime;

/**
 * 学习计划步骤持久化行。
 *
 * @author luyan
 */
public record LearningPlanStepRow(
        Long id,
        Long planId,
        int sortOrder,
        String title,
        String action,
        String acceptance,
        LocalDateTime completedAt) {
}
