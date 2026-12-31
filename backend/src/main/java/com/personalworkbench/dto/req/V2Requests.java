package com.personalworkbench.dto.req;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * V2 学习关联与 TraceBot 人工闭环请求参数。
 *
 * @author luyan
 */
public final class V2Requests {
    private V2Requests() {
    }

    public record TraceBotConfigRequest(@Size(max = 512) String entryUrl) {
    }

    public record TraceBotBackfillRequest(
            @NotBlank @Size(min = 8, max = 64) String idempotencyKey,
            @NotBlank @Size(max = 12000) String summary,
            @NotBlank @Size(max = 8000) String conclusion,
            @Size(max = 512) String sessionRef,
            @NotBlank String status,
            @Size(max = 8000) String rootCause,
            @Size(max = 512) String reviewAction,
            @NotNull Boolean confirmed) {
    }

    public record LearningTrackRequest(
            @NotBlank @Size(max = 128) String name,
            @Size(max = 512) String summary,
            @NotNull Long taskId,
            @Size(max = 64) String localRef,
            @Size(max = 512) String nextStep) {
    }
}
