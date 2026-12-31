package com.personalworkbench.dto.resp;

import java.time.LocalDateTime;
import java.util.List;

/**
 * V2 学习关联与 TraceBot 人工闭环响应。
 *
 * @author luyan
 */
public final class V2Responses {
    private V2Responses() {
    }

    public record TraceBotConfigResponse(String entryUrl, boolean configured, LocalDateTime updatedAt) {
    }

    public record TraceBotPreviewResponse(String summary, List<String> redactions, boolean redacted) {
    }

    public record TraceBotRecordResponse(Long id, Long issueId, String idempotencyKey, String summary,
                                         String conclusion, String sessionRef, String statusBefore,
                                         String statusAfter, LocalDateTime createdAt) {
    }

    public record TraceBotBackfillResponse(IssueDetailResponse issue, TraceBotRecordResponse record,
                                           boolean duplicate) {
    }

    public record LearningStepResponse(Long id, String title, boolean done) {
    }

    public record LearningTrackResponse(Long id, String name, String summary, Long taskId, Long projectId,
                                        String projectName, String taskTitle, String localRef,
                                        String nextStep, String derivedNextStep, int completedSteps,
                                        int totalSteps, List<LearningStepResponse> steps,
                                        LocalDateTime updatedAt) {
    }
}
