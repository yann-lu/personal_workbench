package com.personalworkbench.service;

import com.personalworkbench.common.BizException;
import com.personalworkbench.config.WorkbenchAiProperties;
import com.personalworkbench.dto.req.AiRequirementRecordRequest;
import com.personalworkbench.dto.req.AiRequirementUpdateRequest;
import com.personalworkbench.dto.req.Requests;
import com.personalworkbench.dto.resp.AiRecordRequirementResponse;
import com.personalworkbench.dto.resp.ProjectPickResponse;
import com.personalworkbench.dto.resp.RequirementDetailResponse;
import com.personalworkbench.dto.resp.RequirementLinkSummary;
import com.personalworkbench.dto.resp.RequirementResponse;
import com.personalworkbench.entity.Field;
import com.personalworkbench.mapper.FieldMapper;
import com.personalworkbench.mapper.RequirementAiMapper;
import com.personalworkbench.mapper.WorkbenchExtensionMapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RequirementAiService {
    private static final int SEARCH_LIMIT = 50;

    private final WorkbenchExtensionService extensionService;
    private final WorkbenchExtensionMapper extensionMapper;
    private final RequirementAiMapper requirementAiMapper;
    private final TaskService taskService;
    private final TaskContentService contentService;
    private final FieldMapper fieldMapper;
    private final RequirementStatusSupport statusSupport;
    private final WorkbenchAiProperties aiProperties;

    private static String now() {
        return LocalDateTime.now(FieldValueCodec.ZONE).toString();
    }

    @Transactional(readOnly = true)
    public List<ProjectPickResponse> listProjects() {
        return requirementAiMapper.listActiveProjects().stream()
                .map(row -> new ProjectPickResponse(((Number) row.get("id")).longValue(),
                        String.valueOf(row.get("name"))))
                .toList();
    }

    @Transactional(readOnly = true)
    public RequirementDetailResponse getRequirement(Long taskId) {
        RequirementResponse card = extensionService.getRequirement(taskId);
        return buildDetail(card);
    }

    @Transactional(readOnly = true)
    public List<RequirementDetailResponse> searchRequirements(String query, Long projectId) {
        List<Long> ids = requirementAiMapper.searchTaskIds(blankToNull(query), projectId, SEARCH_LIMIT);
        List<RequirementDetailResponse> result = new ArrayList<>();
        for (Long id : ids) {
            result.add(getRequirement(id));
        }
        return result;
    }

    @Transactional
    public AiRecordRequirementResponse recordRequirement(AiRequirementRecordRequest request) {
        String title = required(request.title(), 128, "标题");
        String externalUrl = optionalExternalUrl(request.requirementUrl());
        String externalNorm = RequirementTemplateSupport.normalizeExternalUrl(externalUrl);
        String idemKey = resolveIdempotencyKey(request.idempotencyKey(), externalNorm);
        long projectId = resolveProjectId(request.projectId(), request.projectName());
        String fingerprint = RequirementTemplateSupport.fingerprint(projectId, title, externalNorm);

        ExistingHit hit = findExisting(idemKey, externalNorm);
        if (hit != null) {
            assertSameFingerprint(hit.fingerprint(), fingerprint);
            return new AiRecordRequirementResponse(getRequirement(hit.taskId()), false);
        }

        String ref = localRef(request.localRef());
        String nextStep = optional(request.nextStep(), 512, "下一步");
        String timestamp = now();
        try {
            Long taskId = taskService.createTask(projectId,
                    new Requests.TaskCreateRequest(title, null, null)).getId();
            String markdown = RequirementTemplateSupport.buildMarkdown(request.background(), request.goal(),
                    request.acceptance(), nextStep, request.relatedDocs());
            contentService.save(taskId, new Requests.ContentSaveRequest(markdown, 0));
            requirementAiMapper.insertRequirementMeta(taskId, nextStep, externalUrl, externalNorm, ref, idemKey,
                    fingerprint, timestamp);
            if (request.statusOptionId() != null && !request.statusOptionId().isBlank()) {
                applyStatus(taskId, projectId, request.statusOptionId().trim());
            }
            extensionMapper.touchTaskUpdated(taskId, timestamp);
            return new AiRecordRequirementResponse(getRequirement(taskId), true);
        } catch (DataIntegrityViolationException ex) {
            ExistingHit race = findExisting(idemKey, externalNorm);
            if (race != null) {
                assertSameFingerprint(race.fingerprint(), fingerprint);
                return new AiRecordRequirementResponse(getRequirement(race.taskId()), false);
            }
            throw ex;
        }
    }

    @Transactional
    public RequirementDetailResponse updateRequirement(Long taskId, AiRequirementUpdateRequest request) {
        RequirementResponse card = extensionService.getRequirement(taskId);
        RequirementTemplateSupport.Sections current = RequirementTemplateSupport.parse(
                contentService.get(taskId).getMarkdown());
        String title = request.title() != null ? required(request.title(), 128, "标题") : card.title();
        String externalUrl = request.requirementUrl() != null
                ? optionalExternalUrl(request.requirementUrl()) : card.externalUrl();
        String externalNorm = RequirementTemplateSupport.normalizeExternalUrl(externalUrl);
        String nextStep = request.nextStep() != null
                ? optional(request.nextStep(), 512, "下一步") : card.nextStep();
        String background = request.background() != null ? request.background() : current.background();
        String goal = request.goal() != null ? request.goal() : current.goal();
        String acceptance = request.acceptance() != null ? request.acceptance() : current.acceptance();
        String relatedDocs = request.relatedDocs() != null ? request.relatedDocs() : current.relatedDocs();
        String ref = request.localRef() != null ? localRef(request.localRef()) : card.localRef();
        String fingerprint = RequirementTemplateSupport.fingerprint(card.projectId(), title, externalNorm);
        String timestamp = now();

        if (!title.equals(card.title())) {
            taskService.updateTask(taskId, new Requests.TaskUpdateRequest(title));
        }
        String markdown = RequirementTemplateSupport.buildMarkdown(background, goal, acceptance, nextStep,
                relatedDocs);
        var content = contentService.get(taskId);
        contentService.save(taskId, new Requests.ContentSaveRequest(markdown, content.getVersion()));
        requirementAiMapper.updateRequirementMeta(taskId, nextStep, externalUrl, externalNorm, ref, fingerprint,
                timestamp);
        if (request.statusOptionId() != null && !request.statusOptionId().isBlank()) {
            applyStatus(taskId, card.projectId(), request.statusOptionId().trim());
        }
        extensionMapper.touchTaskUpdated(taskId, timestamp);
        return getRequirement(taskId);
    }

    private record ExistingHit(long taskId, String fingerprint) {}

    private ExistingHit findExisting(String idemKey, String externalNorm) {
        if (idemKey != null) {
            var row = requirementAiMapper.findByIdempotencyKey(idemKey);
            if (row != null) {
                return new ExistingHit(row.taskId(), row.fingerprint());
            }
        }
        if (externalNorm != null) {
            var row = requirementAiMapper.findByExternalUrlNorm(externalNorm);
            if (row != null) {
                return new ExistingHit(row.taskId(), row.fingerprint());
            }
        }
        return null;
    }

    private void assertSameFingerprint(String stored, String incoming) {
        if (stored != null && !stored.equals(incoming)) {
            throw BizException.conflict("幂等键或需求链接已存在且关键内容不一致，请改用 update_requirement 或核对标题/项目");
        }
    }

    private String resolveIdempotencyKey(String explicit, String externalNorm) {
        if (explicit != null && !explicit.isBlank()) {
            return explicit.trim();
        }
        if (externalNorm != null) {
            String hex = RequirementTemplateSupport.fingerprint(0L, "", externalNorm);
            return "url:" + hex.substring(0, Math.min(48, hex.length()));
        }
        throw BizException.badRequest("请提供 idempotencyKey 或 requirementUrl");
    }

    private long resolveProjectId(Long projectId, String projectName) {
        if (projectId != null) {
            if (!extensionMapper.projectExists(projectId)) {
                throw BizException.badRequest("项目不存在: " + projectId);
            }
            return projectId;
        }
        if (projectName != null && !projectName.isBlank()) {
            List<ProjectPickResponse> matches = listProjects().stream()
                    .filter(p -> p.name().equals(projectName.trim()))
                    .toList();
            if (matches.size() == 1) {
                return matches.get(0).id();
            }
            if (matches.isEmpty()) {
                throw BizException.badRequest("未找到名为「" + projectName.trim() + "」的项目");
            }
            throw BizException.badRequest("项目名称「" + projectName.trim() + "」匹配多个项目，请使用 projectId");
        }
        if (aiProperties.getDefaultProjectId() != null) {
            long id = aiProperties.getDefaultProjectId();
            if (!extensionMapper.projectExists(id)) {
                throw BizException.badRequest("配置的默认项目不存在");
            }
            return id;
        }
        List<ProjectPickResponse> active = listProjects();
        if (active.size() == 1) {
            return active.get(0).id();
        }
        String choices = active.stream().map(p -> p.id() + "=" + p.name())
                .collect(Collectors.joining(", "));
        throw BizException.badRequest("请指定 projectId 或 projectName；可选项目：" + choices);
    }

    private void applyStatus(Long taskId, long projectId, String statusOptionId) {
        Field statusField = fieldMapper.selectOne(new QueryWrapper<Field>()
                .eq("project_id", projectId).eq("is_builtin", 1).eq("name", "status"));
        if (statusField == null) {
            throw BizException.badRequest("项目未配置状态字段");
        }
        taskService.patchField(taskId, statusField.getId(), statusOptionId);
    }

    private RequirementDetailResponse buildDetail(RequirementResponse card) {
        String markdown = contentService.get(card.taskId()).getMarkdown();
        RequirementTemplateSupport.Sections sections = RequirementTemplateSupport.parse(markdown);
        String statusOptionId = requirementAiMapper.statusOptionId(card.taskId());
        String statusName = statusSupport.resolveStatusName(card.projectId(), statusOptionId);
        String projectName = extensionMapper.projectName(card.projectId());
        List<RequirementLinkSummary> issues = requirementAiMapper.listIssuesForTask(card.taskId()).stream()
                .map(r -> new RequirementLinkSummary(r.id(), r.title(), r.context()))
                .toList();
        List<RequirementLinkSummary> children = requirementAiMapper.listChildTasks(card.taskId()).stream()
                .map(r -> new RequirementLinkSummary(r.id(), r.title(), null))
                .toList();
        return new RequirementDetailResponse(card.taskId(), card.projectId(), projectName, card.title(),
                card.externalUrl(), sections.background(), sections.goal(), sections.acceptance(),
                card.nextStep() != null ? card.nextStep() : sections.nextStep(),
                sections.relatedDocs(), markdown, card.localRef(), statusOptionId, statusName, card.updatedAt(),
                issues, children);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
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

    private static String optionalExternalUrl(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() > 512) {
            throw BizException.badRequest("需求链接不能超过 512 字符");
        }
        return trimmed;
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