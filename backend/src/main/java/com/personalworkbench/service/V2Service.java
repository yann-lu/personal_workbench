package com.personalworkbench.service;

import com.personalworkbench.common.BizException;
import com.personalworkbench.dto.req.V2Requests;
import com.personalworkbench.dto.resp.IssueDetailResponse;
import com.personalworkbench.dto.resp.IssueRecordResponse;
import com.personalworkbench.dto.resp.V2Responses;
import com.personalworkbench.mapper.IssueAiMapper;
import com.personalworkbench.mapper.V2Mapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * V2 学习关联与 TraceBot 人工闭环业务编排。
 *
 * <p>TraceBot 服务端只保存公开 HTTPS 入口和人工确认后的回填记录，不发起外部请求、
 * 不保存密钥、不自动发送摘要；本机回环入口只保存在浏览器本机。幂等键保证重试与重复提交
 * 不会重复修改问题状态或时间线。
 *
 * @author luyan
 */
@Service
@RequiredArgsConstructor
public class V2Service {
    private static final Set<String> ISSUE_STATUSES = Set.of("investigating", "review", "resolved");
    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    private static final Pattern IP = Pattern.compile("\\b(?:\\d{1,3}\\.){3}\\d{1,3}\\b");
    private static final Pattern PHONE = Pattern.compile("(?<!\\d)1[3-9]\\d{9}(?!\\d)");
    private static final Pattern SECRET = Pattern.compile(
            "(?i)(?:Bearer\\s+[A-Za-z0-9._~+/=-]{8,}|sk-[A-Za-z0-9_-]{8,}|gh[pousr]_[A-Za-z0-9]{8,}"
                    + "|(?:token|secret|password|passwd|api[_-]?key)\\s*[:=]\\s*[A-Za-z0-9._~+/=-]{6,}"
                    + "|\\b[A-Za-z0-9._~+/=-]{32,}\\b)");
    private static final Pattern PATH = Pattern.compile(
            "(?:/Users/|/home/|/var/|/opt/|[A-Za-z]:\\\\)[^\\s，。；;,.）)]*");
    private static final int MAX_SUMMARY = 12000;
    private static final int MAX_CONCLUSION = 8000;
    private static final int MAX_TEXT = 8000;
    private static final Set<String> LOOPBACK_HOSTS = Set.of("localhost", "127.0.0.1", "[::1]");
    private static final String TRACEBOT_SERVER_ENTRY_MESSAGE =
            "TraceBot 服务端入口仅支持公开 HTTPS 地址；本机回环入口只保存在浏览器本机";

    private final V2Mapper mapper;
    private final WorkbenchExtensionService extensionService;
    private final IssueAiService issueAiService;
    private final IssueAiMapper issueAiMapper;

    private static String now() {
        return LocalDateTime.now(FieldValueCodec.ZONE).toString();
    }

    private static String trimToNull(String value, int max, String label) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() > max) {
            throw BizException.badRequest(label + "不能超过 " + max + " 字符");
        }
        return trimmed;
    }

    private static String required(String value, int max, String label) {
        String result = trimToNull(value, max, label);
        if (result == null) {
            throw BizException.badRequest(label + "不能为空");
        }
        return result;
    }

    private static String localRef(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(value.trim()).toString();
        } catch (IllegalArgumentException ex) {
            throw BizException.badRequest("本地笔记引用必须是授权文件标识");
        }
    }

    private static String httpsEntry(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() > 512) {
            throw BizException.badRequest("TraceBot 入口不能超过 512 字符");
        }
        try {
            URI uri = URI.create(trimmed);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                    || uri.getRawUserInfo() != null
                    || LOOPBACK_HOSTS.contains(uri.getHost().toLowerCase(Locale.ROOT))) {
                throw BizException.badRequest(TRACEBOT_SERVER_ENTRY_MESSAGE);
            }
            return uri.toString();
        } catch (IllegalArgumentException ex) {
            throw BizException.badRequest(TRACEBOT_SERVER_ENTRY_MESSAGE);
        }
    }

    private static String statusLabel(String status) {
        return switch (status) {
            case "investigating" -> "排查中";
            case "review" -> "待跟进";
            case "resolved" -> "已解决";
            default -> status;
        };
    }

    private static String validStatus(String value) {
        String status = value == null ? "" : value.trim();
        if (!ISSUE_STATUSES.contains(status)) {
            throw BizException.badRequest("问题状态无效");
        }
        return status;
    }

    /* ---------- TraceBot 配置与预览 ---------- */

    @Transactional(readOnly = true)
    public V2Responses.TraceBotConfigResponse getTraceBotConfig() {
        String url = mapper.findTraceBotEntryUrl();
        return new V2Responses.TraceBotConfigResponse(url, url != null && !url.isBlank(),
                mapper.findTraceBotUpdatedAt());
    }

    @Transactional
    public V2Responses.TraceBotConfigResponse saveTraceBotConfig(V2Requests.TraceBotConfigRequest request) {
        String entry = httpsEntry(request == null ? null : request.entryUrl());
        mapper.saveTraceBotEntryUrl(entry, now());
        return getTraceBotConfig();
    }

    @Transactional(readOnly = true)
    public V2Responses.TraceBotPreviewResponse traceBotPreview(Long issueId) {
        IssueRecordResponse issue = extensionService.getIssue(issueId);
        List<String> parts = new ArrayList<>();
        parts.add("问题：" + issue.title());
        if (issue.systemName() != null || issue.environment() != null) {
            parts.add("系统 / 环境：" + (issue.systemName() == null ? "未填写" : issue.systemName())
                    + " / " + (issue.environment() == null ? "未填写" : issue.environment()));
        }
        add(parts, "现象", issue.symptom());
        add(parts, "影响", issue.impact());
        add(parts, "已排查", issue.steps());
        add(parts, "当前根因", issue.rootCause());
        add(parts, "验证 / 解决", issue.resolution());
        add(parts, "下一步", issue.reviewAction());
        String raw = String.join("\n", parts);
        if (raw.length() > MAX_SUMMARY) {
            raw = raw.substring(0, MAX_SUMMARY);
        }
        List<String> redactions = new ArrayList<>();
        String sanitized = redact(raw, EMAIL, "[邮箱已脱敏]", "邮箱", redactions);
        sanitized = redact(sanitized, SECRET, "[密钥/令牌已脱敏]", "密钥或令牌", redactions);
        sanitized = redact(sanitized, PATH, "[本机路径已脱敏]", "本机路径", redactions);
        sanitized = redact(sanitized, IP, "[IP 已脱敏]", "IP", redactions);
        sanitized = redact(sanitized, PHONE, "[号码已脱敏]", "手机号", redactions);
        return new V2Responses.TraceBotPreviewResponse(sanitized, dedupe(redactions), !redactions.isEmpty());
    }

    private static void add(List<String> parts, String label, String value) {
        if (value != null && !value.isBlank()) {
            parts.add(label + "：" + value.trim());
        }
    }

    private static String redact(String input, Pattern pattern, String replacement, String label,
                                 List<String> redactions) {
        var matcher = pattern.matcher(input);
        StringBuffer sb = new StringBuffer();
        boolean changed = false;
        while (matcher.find()) {
            matcher.appendReplacement(sb, replacement);
            changed = true;
        }
        matcher.appendTail(sb);
        if (changed) {
            redactions.add(label);
        }
        return sb.toString();
    }

    private static List<String> dedupe(List<String> values) {
        return new ArrayList<>(new LinkedHashSet<>(values));
    }

    /* ---------- TraceBot 人工回填 ---------- */

    @Transactional
    public V2Responses.TraceBotBackfillResponse backfillIssue(Long issueId, V2Requests.TraceBotBackfillRequest request) {
        if (request == null || !Boolean.TRUE.equals(request.confirmed())) {
            throw BizException.badRequest("请先人工核对结论并确认回填");
        }
        String key = required(request.idempotencyKey(), 64, "幂等键");
        if (key.length() < 8) {
            throw BizException.badRequest("幂等键长度不足");
        }
        String summary = required(request.summary(), MAX_SUMMARY, "脱敏摘要");
        String conclusion = required(request.conclusion(), MAX_CONCLUSION, "结论");
        String sessionRef = trimToNull(request.sessionRef(), 512, "会话引用");
        String targetStatus = validStatus(request.status());
        IssueRecordResponse current = extensionService.getIssue(issueId);

        V2Responses.TraceBotRecordResponse existing = mapper.findTraceRecordByKey(key);
        if (existing != null) {
            if (!samePayload(existing, issueId, summary, conclusion, sessionRef, targetStatus)) {
                throw BizException.conflict("幂等键已用于不同的回填内容，请取消后重新进入排查流程");
            }
            return new V2Responses.TraceBotBackfillResponse(issueAiService.getIssue(issueId), existing, true);
        }

        String timestamp = now();
        int inserted = mapper.insertTraceRecordIfAbsent(issueId, key, summary, conclusion, sessionRef,
                current.status(), targetStatus, timestamp);
        if (inserted == 0) {
            V2Responses.TraceBotRecordResponse race = mapper.findTraceRecordByKey(key);
            if (race == null) {
                throw BizException.conflict("回填记录冲突，请重试");
            }
            if (!samePayload(race, issueId, summary, conclusion, sessionRef, targetStatus)) {
                throw BizException.conflict("幂等键已用于不同的回填内容，请取消后重新进入排查流程");
            }
            return new V2Responses.TraceBotBackfillResponse(issueAiService.getIssue(issueId), race, true);
        }

        String rootCause = request.rootCause() != null && !request.rootCause().isBlank()
                ? trimToNull(request.rootCause(), MAX_TEXT, "根因") : current.rootCause();
        String reviewAction = request.reviewAction() != null && !request.reviewAction().isBlank()
                ? trimToNull(request.reviewAction(), 512, "下一步") : current.reviewAction();
        String lastSeenAt = current.lastSeenAt() != null ? current.lastSeenAt().toString()
                : (current.occurredAt() != null ? current.occurredAt().toString() : timestamp);
        issueAiMapper.patchIssue(issueId, current.title(), current.occurredAt(), current.systemName(),
                current.environment(), current.symptom(), current.impact(), current.steps(), rootCause,
                current.resolution(), reviewAction, targetStatus, current.taskId(), current.localRef(),
                current.occurrenceCount(), lastSeenAt, timestamp);
        if (!targetStatus.equals(current.status())) {
            issueAiMapper.appendTimeline(issueId, "status",
                    statusLabel(current.status()) + " → " + statusLabel(targetStatus), timestamp);
        }
        String timelineText = "TraceBot 人工回填：" + conclusion
                + (sessionRef == null ? "" : "\n会话引用：" + sessionRef);
        issueAiMapper.appendTimeline(issueId, "tracebot", timelineText, timestamp);
        V2Responses.TraceBotRecordResponse saved = mapper.findTraceRecordByKey(key);
        IssueDetailResponse detail = issueAiService.getIssue(issueId);
        return new V2Responses.TraceBotBackfillResponse(detail, saved, false);
    }

    private static boolean samePayload(V2Responses.TraceBotRecordResponse existing, Long issueId, String summary,
                                       String conclusion, String sessionRef, String statusAfter) {
        return existing.issueId().equals(issueId) && existing.summary().equals(summary)
                && existing.conclusion().equals(conclusion) && Objects.equals(existing.sessionRef(), sessionRef)
                && Objects.equals(existing.statusAfter(), statusAfter);
    }

    @Transactional(readOnly = true)
    public List<V2Responses.TraceBotRecordResponse> listTraceRecords(Long issueId) {
        extensionService.getIssue(issueId);
        return mapper.listTraceRecords(issueId);
    }

    /* ---------- 学习关联 ---------- */

    @Transactional(readOnly = true)
    public List<V2Responses.LearningTrackResponse> listLearningTracks() {
        return mapper.listLearningTracks().stream().map(this::toLearningResponse).toList();
    }

    @Transactional(readOnly = true)
    public V2Responses.LearningTrackResponse getLearningTrack(Long id) {
        V2Mapper.TrackRow row = mapper.getLearningTrack(id);
        if (row == null) {
            throw BizException.notFound("学习项不存在");
        }
        return toLearningResponse(row);
    }

    @Transactional
    public V2Responses.LearningTrackResponse createLearningTrack(V2Requests.LearningTrackRequest request) {
        String name = required(request.name(), 128, "学习名称");
        String summary = trimToNull(request.summary(), 512, "学习说明");
        String ref = localRef(request.localRef());
        String nextStep = trimToNull(request.nextStep(), 512, "下一步");
        validateTask(request.taskId());
        Long id = mapper.insertLearningTrack(name, summary, request.taskId(), ref, nextStep, now());
        return getLearningTrack(id);
    }

    @Transactional
    public V2Responses.LearningTrackResponse updateLearningTrack(Long id, V2Requests.LearningTrackRequest request) {
        V2Mapper.TrackRow current = mapper.getLearningTrack(id);
        if (current == null) {
            throw BizException.notFound("学习项不存在");
        }
        String name = required(request.name(), 128, "学习名称");
        String summary = trimToNull(request.summary(), 512, "学习说明");
        String ref = localRef(request.localRef());
        String nextStep = trimToNull(request.nextStep(), 512, "下一步");
        validateTask(request.taskId());
        mapper.updateLearningTrack(id, name, summary, request.taskId(), ref, nextStep, now());
        return getLearningTrack(id);
    }

    @Transactional
    public void deleteLearningTrack(Long id) {
        if (mapper.getLearningTrack(id) == null) {
            throw BizException.notFound("学习项不存在");
        }
        mapper.deleteLearningTrack(id, now());
    }

    private void validateTask(Long taskId) {
        if (taskId == null || mapper.findTaskInfo(taskId) == null) {
            throw BizException.badRequest("关联任务不存在");
        }
    }

    private V2Responses.LearningTrackResponse toLearningResponse(V2Mapper.TrackRow row) {
        V2Mapper.TaskInfo task = mapper.findTaskInfo(row.taskId());
        if (task == null) {
            throw BizException.badRequest("学习项关联的任务不存在");
        }
        List<V2Mapper.StepRow> children = mapper.listChildSteps(row.taskId());
        List<V2Responses.LearningStepResponse> steps;
        if (children.isEmpty()) {
            steps = List.of(new V2Responses.LearningStepResponse(task.taskId(), task.title(), task.done()));
        } else {
            steps = children.stream()
                    .map(step -> new V2Responses.LearningStepResponse(step.id(), step.title(), step.done()))
                    .toList();
        }
        int completed = (int) steps.stream().filter(V2Responses.LearningStepResponse::done).count();
        String derivedNext = steps.stream().filter(step -> !step.done()).map(V2Responses.LearningStepResponse::title)
                .findFirst().orElse(null);
        if (derivedNext == null) {
            derivedNext = row.nextStep() != null && !row.nextStep().isBlank()
                    ? row.nextStep() : (completed == steps.size() ? "本轮已完成，可回顾笔记并规划下一步" : null);
        }
        return new V2Responses.LearningTrackResponse(row.id(), row.name(), row.summary(), task.taskId(),
                task.projectId(), task.projectName(), task.title(), row.localRef(), row.nextStep(), derivedNext,
                completed, steps.size(), steps, row.updatedAt());
    }
}
