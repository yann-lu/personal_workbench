package com.personalworkbench.dto.resp;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 学习计划预览或已保存响应。
 *
 * @author luyan
 */
public record LearningPlanResponse(
        Long id,
        String title,
        String goal,
        String summary,
        String base,
        Integer dailyMinutes,
        String model,
        int completedSteps,
        int totalSteps,
        List<LearningPlanStepResponse> steps,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
