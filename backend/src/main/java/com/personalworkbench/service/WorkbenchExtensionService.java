package com.personalworkbench.service;

import com.personalworkbench.common.BizException;
import com.personalworkbench.common.PageResult;
import com.personalworkbench.dto.req.IssueRecordRequest;
import com.personalworkbench.dto.req.RequirementRequest;
import com.personalworkbench.dto.req.RequirementUpdateRequest;
import com.personalworkbench.dto.req.ResourceLinkRequest;
import com.personalworkbench.dto.req.Requests;
import com.personalworkbench.dto.resp.IssueRecordResponse;
import com.personalworkbench.dto.resp.RequirementResponse;
import com.personalworkbench.dto.resp.ResourceLinkResponse;
import com.personalworkbench.dto.resp.SearchHitResponse;
import com.personalworkbench.mapper.WorkbenchExtensionMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * @author luyan
 * @classname WorkbenchExtensionService
 * @description 需求、问题和资源的校验与业务编排；不访问本地资料
 * @since 2026-12-19
 */
@Service
@RequiredArgsConstructor
public class WorkbenchExtensionService {
    private static final Set<String> ISSUE_STATUSES = Set.of("investigating", "resolved", "review");
    private final WorkbenchExtensionMapper mapper;
    private final TaskService taskService;
    private final TaskContentService contentService;
    private final RequirementStatusSupport statusSupport;

    private static String now() {
        return LocalDateTime.now(FieldValueCodec.ZONE).toString();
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

    private static String localRef(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(value).toString();
        } catch (IllegalArgumentException ex) {
            throw BizException.badRequest("本地引用必须是授权文件标识");
        }
    }

    private static String httpsUrl(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            URI uri = URI.create(value.trim());
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                    || uri.getUserInfo() != null || uri.getPort() != -1) {
                throw BizException.badRequest("仅支持标准 HTTPS 链接");
            }
            return uri.toString();
        } catch (IllegalArgumentException ex) {
            throw BizException.badRequest("仅支持标准 HTTPS 链接");
        }
    }

    private void taskExists(Long taskId) {
        if (taskId != null && !mapper.taskExists(taskId)) {
            throw BizException.badRequest("关联任务不存在");
        }
    }

    private void projectExists(Long projectId) {
        if (projectId != null && !mapper.projectExists(projectId)) {
            throw BizException.badRequest("关联项目不存在");
        }
    }

    /** 根据现有任务模型创建需求，并把固定模板保存为任务 Markdown。 */
    @Transactional
    public RequirementResponse createRequirement(RequirementRequest request) {
        String title = required(request.title(), 128, "标题");
        String externalUrl = httpsUrl(request.externalUrl());
        String ref = localRef(request.localRef());
        Long taskId = taskService.createTask(request.projectId(),
                new Requests.TaskCreateRequest(title, null, null)).getId();
        String markdown = RequirementTemplateSupport.buildMarkdown(request.background(), request.goal(),
                request.acceptance(), request.nextStep(), request.relatedDocs());
        contentService.save(taskId, new Requests.ContentSaveRequest(markdown, 0));
        mapper.insertRequirement(taskId, optional(request.nextStep(), 512, "下一步"), externalUrl, ref, now());
        if (request.statusOptionId() != null && !request.statusOptionId().isBlank()) {
            var field = mapper.findStatusFieldId(request.projectId());
            if (field != null) {
                taskService.patchField(taskId, field, request.statusOptionId().trim());
            }
        }
        return getRequirement(taskId);
    }

    private String safeMarkdown(String value) {
        return value == null ? "" : value.trim();
    }

    @Transactional(readOnly = true)
    public List<RequirementResponse> listRequirements() {
        return enrichRequirements(mapper.listRequirements());
    }

    @Transactional(readOnly = true)
    public PageResult<RequirementResponse> listRequirementsPage(Long projectId, String query, int page, int size) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), 100);
        PageResult<RequirementResponse> pageResult = mapper.listRequirementsPage(projectId, query, safePage, safeSize);
        return new PageResult<>(enrichRequirements(pageResult.getRecords()), pageResult.getTotal(),
                pageResult.getPage(), pageResult.getSize());
    }

    private List<RequirementResponse> enrichRequirements(List<RequirementResponse> rows) {
        return rows.stream().map(row -> new RequirementResponse(row.taskId(), row.projectId(), row.projectName(),
                row.title(), row.nextStep(), row.externalUrl(), row.localRef(), row.statusOptionId(),
                statusSupport.resolveStatusName(row.projectId(), row.statusOptionId()), row.updatedAt())).toList();
    }

    @Transactional(readOnly = true)
    public RequirementResponse getRequirement(Long taskId) {
        RequirementResponse row = mapper.getRequirement(taskId);
        if (row == null) {
            throw BizException.notFound("需求任务不存在");
        }
        return enrichRequirements(List.of(row)).get(0);
    }

    @Transactional
    public RequirementResponse updateRequirement(Long taskId, RequirementUpdateRequest request) {
        RequirementResponse current = getRequirement(taskId);
        String nextStep = request.nextStep() != null
                ? optional(request.nextStep(), 512, "下一步") : current.nextStep();
        String externalUrl = request.externalUrl() != null
                ? httpsUrl(request.externalUrl()) : current.externalUrl();
        String ref = request.localRef() != null ? localRef(request.localRef()) : current.localRef();
        if (request.title() != null || request.background() != null || request.goal() != null
                || request.acceptance() != null || request.relatedDocs() != null || request.nextStep() != null) {
            RequirementTemplateSupport.Sections sections = RequirementTemplateSupport.parse(
                    contentService.get(taskId).getMarkdown());
            String title = request.title() != null ? required(request.title(), 128, "标题") : current.title();
            if (!title.equals(current.title())) {
                taskService.updateTask(taskId, new Requests.TaskUpdateRequest(title));
            }
            String markdown = RequirementTemplateSupport.buildMarkdown(
                    request.background() != null ? request.background() : sections.background(),
                    request.goal() != null ? request.goal() : sections.goal(),
                    request.acceptance() != null ? request.acceptance() : sections.acceptance(),
                    nextStep != null ? nextStep : sections.nextStep(),
                    request.relatedDocs() != null ? request.relatedDocs() : sections.relatedDocs());
            var content = contentService.get(taskId);
            contentService.save(taskId, new Requests.ContentSaveRequest(markdown, content.getVersion()));
        }
        mapper.updateRequirement(taskId, nextStep, externalUrl, ref, now());
        if (request.statusOptionId() != null && !request.statusOptionId().isBlank()) {
            var field = mapper.findStatusFieldId(current.projectId());
            if (field != null) {
                taskService.patchField(taskId, field, request.statusOptionId().trim());
            }
        }
        return getRequirement(taskId);
    }

    @Transactional(readOnly = true)
    public List<IssueRecordResponse> listIssues(String systemName, String status, LocalDate from, LocalDate to,
                                                 Long taskId) {
        IssueListFilters filters = issueListFilters(systemName, status, from, to, taskId);
        return mapper.listIssues(filters.systemName(), filters.status(), filters.from(), filters.to(),
                filters.taskId());
    }

    @Transactional(readOnly = true)
    public com.personalworkbench.common.PageResult<IssueRecordResponse> listIssuesPage(String systemName,
            String status, LocalDate from, LocalDate to, Long taskId, int page, int size) {
        IssueListFilters filters = issueListFilters(systemName, status, from, to, taskId);
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), 100);
        return mapper.listIssuesPage(filters.systemName(), filters.status(), filters.from(), filters.to(),
                filters.taskId(), safePage, safeSize);
    }

    private IssueListFilters issueListFilters(String systemName, String status, LocalDate from, LocalDate to,
                                              Long taskId) {
        return new IssueListFilters(optional(systemName, 128, "系统"),
                status == null || status.isBlank() ? null : validStatus(status), from, to, taskId);
    }

    private record IssueListFilters(String systemName, String status, LocalDate from, LocalDate to, Long taskId) {}

    @Transactional(readOnly = true)
    public IssueRecordResponse getIssue(Long id) {
        IssueRecordResponse row = mapper.getIssue(id);
        if (row == null) {
            throw BizException.notFound("问题记录不存在");
        }
        return row;
    }

    private String validStatus(String status) {
        String value = status == null || status.isBlank() ? "investigating" : status.trim();
        if (!ISSUE_STATUSES.contains(value)) {
            throw BizException.badRequest("问题状态无效");
        }
        return value;
    }

    @Transactional
    public IssueRecordResponse createIssue(IssueRecordRequest request) {
        taskExists(request.taskId());
        Long id = mapper.insertIssue(request, required(request.title(), 128, "标题"),
                optional(request.systemName(), 128, "系统"), optional(request.environment(), 64, "环境"),
                validStatus(request.status()), localRef(request.localRef()), now());
        return getIssue(id);
    }

    @Transactional
    public IssueRecordResponse updateIssue(Long id, IssueRecordRequest request) {
        getIssue(id);
        taskExists(request.taskId());
        mapper.updateIssue(id, request, required(request.title(), 128, "标题"),
                optional(request.systemName(), 128, "系统"), optional(request.environment(), 64, "环境"),
                validStatus(request.status()), localRef(request.localRef()), now());
        return getIssue(id);
    }

    @Transactional
    public void deleteIssue(Long id) {
        getIssue(id);
        mapper.deleteIssue(id, now());
    }

    @Transactional(readOnly = true)
    public List<ResourceLinkResponse> listResources() {
        return mapper.listResources();
    }

    @Transactional(readOnly = true)
    public ResourceLinkResponse getResource(Long id) {
        ResourceLinkResponse row = mapper.getResource(id);
        if (row == null) {
            throw BizException.notFound("资源不存在");
        }
        return row;
    }

    @Transactional
    public ResourceLinkResponse createResource(ResourceLinkRequest request) {
        projectExists(request.projectId());
        Long id = mapper.insertResource(request, required(request.name(), 128, "名称"),
                required(request.url(), 2048, "资源值"), optional(request.description(), 512, "描述"),
                optional(request.category(), 64, "分类"), optional(request.tags(), 256, "标签"), now());
        return getResource(id);
    }

    @Transactional
    public ResourceLinkResponse updateResource(Long id, ResourceLinkRequest request) {
        getResource(id);
        projectExists(request.projectId());
        mapper.updateResource(id, request, required(request.name(), 128, "名称"),
                required(request.url(), 2048, "资源值"), optional(request.description(), 512, "描述"),
                optional(request.category(), 64, "分类"), optional(request.tags(), 256, "标签"), now());
        return getResource(id);
    }

    @Transactional
    public void deleteResource(Long id) {
        getResource(id);
        mapper.deleteResource(id, now());
    }

    @Transactional(readOnly = true)
    public List<SearchHitResponse> search(String query) {
        String term = required(query, 100, "关键词").toLowerCase()
                .replace("!", "!!").replace("%", "!%").replace("_", "!_");
        return mapper.search("%" + term + "%");
    }
}
