package com.personalworkbench.service;

import com.personalworkbench.common.BizException;
import com.personalworkbench.dto.req.AiIssueRecordRequest;
import com.personalworkbench.dto.req.AiIssueUpdateRequest;
import com.personalworkbench.dto.resp.AiRecordIssueResponse;
import com.personalworkbench.dto.resp.IssueDetailResponse;
import com.personalworkbench.dto.resp.IssueRecordResponse;
import com.personalworkbench.mapper.IssueAiMapper;
import com.personalworkbench.mapper.WorkbenchExtensionMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class IssueAiService {
    private static final int SEARCH_LIMIT = 50;

    private final WorkbenchExtensionService extensionService;
    private final WorkbenchExtensionMapper extensionMapper;
    private final IssueAiMapper issueAiMapper;

    private static String now() {
        return LocalDateTime.now(FieldValueCodec.ZONE).toString();
    }

    @Transactional(readOnly = true)
    public IssueDetailResponse getIssue(Long id) {
        IssueRecordResponse issue = extensionService.getIssue(id);
        return new IssueDetailResponse(issue, issueAiMapper.listTimeline(id));
    }

    @Transactional(readOnly = true)
    public List<IssueDetailResponse> searchIssues(String query, String systemName, String status, LocalDate from,
                                                   LocalDate to, Long taskId) {
        String normalizedStatus = status == null || status.isBlank() ? null : validStatus(status);
        List<Long> ids = issueAiMapper.searchIssueIds(blankToNull(query), blankToNull(systemName), normalizedStatus,
                from, to, taskId, SEARCH_LIMIT);
        List<IssueDetailResponse> result = new ArrayList<>();
        for (Long id : ids) {
            result.add(getIssue(id));
        }
        return result;
    }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value.trim();
  }

    @Transactional
    public AiRecordIssueResponse recordIssue(AiIssueRecordRequest request) {
        String key = request.idempotencyKey().trim();
        Long existingId = issueAiMapper.findIssueIdByIdempotencyKey(key);
        if (existingId != null) {
            return new AiRecordIssueResponse(getIssue(existingId), false);
        }
        String title = required(request.title(), 128, "标题");
        String systemName = optional(request.systemName(), 128, "系统");
        String environment = optional(request.environment(), 64, "环境");
        String status = validStatus(request.status());
        String ref = localRef(request.localRef());
        validateTask(request.taskId());
        String timestamp = now();
        String seenAt = request.occurredAt() != null ? request.occurredAt().toString() : timestamp;
        try {
            Long id = issueAiMapper.insertIssue(request, title, systemName, environment, status, ref, timestamp,
                    seenAt);
            if (request.timelineNote() != null && !request.timelineNote().isBlank()) {
                issueAiMapper.appendTimeline(id, "note", request.timelineNote().trim(), timestamp);
            } else {
                issueAiMapper.appendTimeline(id, "created", "AI 记录问题", timestamp);
            }
            return new AiRecordIssueResponse(getIssue(id), true);
        } catch (DataIntegrityViolationException ex) {
            Long raceId = issueAiMapper.findIssueIdByIdempotencyKey(key);
            if (raceId != null) {
                return new AiRecordIssueResponse(getIssue(raceId), false);
            }
            throw ex;
        }
    }

    @Transactional
    public IssueDetailResponse updateIssue(Long id, AiIssueUpdateRequest request) {
        IssueRecordResponse current = extensionService.getIssue(id);
        String timestamp = now();
        int occurrenceCount = current.occurrenceCount();
        String lastSeenAt = current.lastSeenAt() != null ? current.lastSeenAt().toString()
                : (current.occurredAt() != null ? current.occurredAt().toString() : timestamp);
        if (Boolean.TRUE.equals(request.recordOccurrence())) {
            occurrenceCount += 1;
            lastSeenAt = timestamp;
            issueAiMapper.appendTimeline(id, "occurrence",
                    "再次发生（第 " + occurrenceCount + " 次）", timestamp);
        }
        String steps = current.steps();
        if (request.appendSteps() != null && !request.appendSteps().isBlank()) {
            String addition = request.appendSteps().trim();
            steps = steps == null || steps.isBlank() ? addition : steps + "\n" + addition;
            issueAiMapper.appendTimeline(id, "steps", addition, timestamp);
        }
        if (request.timelineNote() != null && !request.timelineNote().isBlank()) {
            issueAiMapper.appendTimeline(id, "note", request.timelineNote().trim(), timestamp);
        }
        String title = request.title() != null ? required(request.title(), 128, "标题") : current.title();
        LocalDateTime occurredAt = request.occurredAt() != null ? request.occurredAt() : current.occurredAt();
        String systemName = request.systemName() != null
                ? optional(request.systemName(), 128, "系统") : current.systemName();
        String environment = request.environment() != null
                ? optional(request.environment(), 64, "环境") : current.environment();
        String symptom = request.symptom() != null ? request.symptom() : current.symptom();
        String impact = request.impact() != null ? request.impact() : current.impact();
        String rootCause = request.rootCause() != null ? request.rootCause() : current.rootCause();
        String resolution = request.resolution() != null ? request.resolution() : current.resolution();
        String reviewAction = request.reviewAction() != null ? request.reviewAction() : current.reviewAction();
        String status = request.status() != null ? validStatus(request.status()) : current.status();
        Long taskId = request.taskId() != null ? request.taskId() : current.taskId();
        String ref = request.localRef() != null ? localRef(request.localRef()) : current.localRef();
        validateTask(taskId);
        issueAiMapper.patchIssue(id, title, occurredAt, systemName, environment, symptom, impact, steps, rootCause,
                resolution, reviewAction, status, taskId, ref, occurrenceCount, lastSeenAt, timestamp);
        if (request.status() != null && !request.status().equals(current.status())) {
            issueAiMapper.appendTimeline(id, "status", current.status() + " → " + status, timestamp);
        }
        return getIssue(id);
    }

    private void validateTask(Long taskId) {
        if (taskId != null && !extensionMapper.taskExists(taskId)) {
            throw BizException.badRequest("关联任务不存在");
        }
    }

    private static String required(String value, int max, String name) {
        String result = value == null ? "" : value.trim();
        if (result.isEmpty() || result.length() > max) {
            throw BizException.badRequest(name + "不能为空且不能超过 " + max + " 字符");
        }
        return result;
    }

    private static String optional(String value, int max, String name) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String result = value.trim();
        if (result.length() > max) {
            throw BizException.badRequest(name + "不能超过 " + max + " 字符");
        }
        return result;
    }

    private static String validStatus(String status) {
        String value = status == null || status.isBlank() ? "investigating" : status.trim();
        if (!Set.of("investigating", "resolved", "review").contains(value)) {
            throw BizException.badRequest("问题状态无效");
        }
        return value;
    }

    private static String localRef(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return java.util.UUID.fromString(value).toString();
        } catch (IllegalArgumentException ex) {
            throw BizException.badRequest("本地引用必须是授权文件标识");
        }
    }
}