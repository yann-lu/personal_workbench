package com.personalworkbench.mapper;

import java.time.LocalDateTime;

/**
 * 学习计划持久化行。
 *
 * @author luyan
 */
public record LearningPlanRow(
        Long id,
        String title,
        String goal,
        String summary,
        String base,
        Integer dailyMinutes,
        String model,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
