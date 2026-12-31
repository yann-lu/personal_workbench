package com.personalworkbench.dto.resp;

/**
 * 学习计划 AI 网关状态；不返回密钥与内部凭据。
 *
 * @author luyan
 */
public record LearningPlanStatusResponse(boolean configured, String model) {
}
