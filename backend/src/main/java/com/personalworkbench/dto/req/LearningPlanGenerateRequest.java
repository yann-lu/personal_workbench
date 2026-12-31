package com.personalworkbench.dto.req;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 学习计划预览生成请求，只包含用户主动填写的目标与选填条件。
 *
 * @author luyan
 */
public record LearningPlanGenerateRequest(
        @NotBlank @Size(max = 1000) String goal,
        @Size(max = 300) String base,
        @Min(5) @Max(240) Integer dailyMinutes) {
}
