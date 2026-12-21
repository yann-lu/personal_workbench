package com.personalworkbench.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.personalworkbench.common.BizException;
import com.personalworkbench.dto.req.Requests;
import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.entity.Capability;
import com.personalworkbench.mapper.CapabilityMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * 能力库服务：MCP / Skill / Function Calling 的统一记录、检索与批量导入。
 *
 * <p>本地扫描与安装由桌面壳（或本地助手）完成，本服务只维护云端数据，
 * 不接触服务器文件系统。
 */
@Service
@RequiredArgsConstructor
public class CapabilityService {

    /** 支持的条目类型 */
    private static final Set<String> TYPES = Set.of("mcp", "skill", "function");
    /** 支持的状态 */
    private static final Set<String> STATUSES = Set.of("inbox", "trying", "using", "archived");
    /** 标签总长度上限（与表字段一致） */
    private static final int TAGS_MAX_LENGTH = 256;

    private final CapabilityMapper capabilityMapper;
    private final ObjectMapper objectMapper;

    /** 全量列表：收藏优先，其次最近更新；个人量级，前端本地过滤 */
    @Transactional(readOnly = true)
    public List<Responses.CapabilityVO> list() {
        return capabilityMapper.selectList(new QueryWrapper<Capability>()
                        .orderByDesc("favorite", "updated_at", "id"))
                .stream()
                .map(this::toVO)
                .toList();
    }

    /** 条目详情 */
    @Transactional(readOnly = true)
    public Responses.CapabilityVO get(Long id) {
        return toVO(mustGet(id));
    }

    /** 新建条目 */
    @Transactional
    public Responses.CapabilityVO create(Requests.CapabilityUpsertRequest request) {
        Capability capability = saveNew(request);
        return toVO(capability);
    }

    /** 全量更新条目 */
    @Transactional
    public Responses.CapabilityVO update(Long id, Requests.CapabilityUpsertRequest request) {
        Capability capability = mustGet(id);
        apply(capability, request);
        capability.setUpdatedAt(LocalDateTime.now(FieldValueCodec.ZONE));
        capabilityMapper.updateById(capability);
        return toVO(capability);
    }

    /** 逻辑删除条目 */
    @Transactional
    public void remove(Long id) {
        mustGet(id);
        capabilityMapper.deleteById(id);
    }

    /** 批量逻辑删除，返回实际删除条数 */
    @Transactional
    public int removeBatch(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        List<Long> distinct = ids.stream()
                .filter(id -> id != null)
                .distinct()
                .toList();
        if (distinct.isEmpty()) {
            return 0;
        }
        return capabilityMapper.delete(new QueryWrapper<Capability>().in("id", distinct));
    }

    /** 切换收藏 */
    @Transactional
    public Responses.CapabilityVO toggleFavorite(Long id) {
        Capability capability = mustGet(id);
        capability.setFavorite(Integer.valueOf(1).equals(capability.getFavorite()) ? 0 : 1);
        capability.setUpdatedAt(LocalDateTime.now(FieldValueCodec.ZONE));
        capabilityMapper.updateById(capability);
        return toVO(capability);
    }

    /** 记录一次本地安装目标（安装动作由桌面壳执行） */
    @Transactional
    public Responses.CapabilityVO markInstalled(Long id, String target) {
        Capability capability = mustGet(id);
        LocalDateTime now = LocalDateTime.now(FieldValueCodec.ZONE);
        capability.setLastInstallTarget(target.trim());
        capability.setLastInstalledAt(now);
        capability.setUpdatedAt(now);
        capabilityMapper.updateById(capability);
        return toVO(capability);
    }

    /**
     * 批量导入：按 type + name 去重，已存在则跳过。
     */
    @Transactional
    public Responses.CapabilityImportResult importBatch(Requests.CapabilityImportRequest request) {
        int created = 0;
        int skipped = 0;
        for (Requests.CapabilityUpsertRequest item : request.items()) {
            String type = normalizeType(item.type());
            applyNameCheck(item.name());
            Long exists = capabilityMapper.selectCount(new QueryWrapper<Capability>()
                    .eq("type", type)
                    .eq("name", item.name().trim()));
            if (exists != null && exists > 0) {
                skipped++;
                continue;
            }
            saveNew(item);
            created++;
        }
        return new Responses.CapabilityImportResult(created, skipped);
    }

    // ---- 内部辅助 ----

    private Capability saveNew(Requests.CapabilityUpsertRequest request) {
        Capability capability = new Capability();
        apply(capability, request);
        LocalDateTime now = LocalDateTime.now(FieldValueCodec.ZONE);
        capability.setCreatedAt(now);
        capability.setUpdatedAt(now);
        capability.setDeleted(0);
        capabilityMapper.insert(capability);
        return capability;
    }

    private void apply(Capability capability, Requests.CapabilityUpsertRequest request) {
        capability.setType(normalizeType(request.type()));
        capability.setName(applyNameCheck(request.name()));
        capability.setSummary(trimToNull(request.summary()));
        capability.setDescription(trimToNull(request.description()));
        capability.setSourceUrl(trimToNull(request.sourceUrl()));
        capability.setInstallCommand(trimToNull(request.installCommand()));
        capability.setContent(trimToNull(request.content()));
        capability.setMetaJson(request.meta() == null || request.meta().isNull()
                ? null : request.meta().toString());
        capability.setTags(normalizeTags(request.tags()));
        capability.setStatus(normalizeStatus(request.status()));
        if (request.favorite() != null) {
            capability.setFavorite(request.favorite() ? 1 : 0);
        } else if (capability.getFavorite() == null) {
            capability.setFavorite(0);
        }
        // sourcePath 只在显式传入时更新，避免编辑条目时把导入来源清空
        if (request.sourcePath() != null) {
            capability.setSourcePath(trimToNull(request.sourcePath()));
        }
    }

    private Capability mustGet(Long id) {
        Capability capability = capabilityMapper.selectById(id);
        if (capability == null) {
            throw BizException.notFound("能力不存在");
        }
        return capability;
    }

    private String normalizeType(String type) {
        String value = type == null ? "" : type.trim().toLowerCase();
        if (!TYPES.contains(value)) {
            throw BizException.badRequest("type 仅支持 mcp/skill/function");
        }
        return value;
    }

    private String normalizeStatus(String status) {
        String value = status == null || status.isBlank() ? "inbox" : status.trim().toLowerCase();
        if (!STATUSES.contains(value)) {
            throw BizException.badRequest("status 仅支持 inbox/trying/using/archived");
        }
        return value;
    }

    private String applyNameCheck(String name) {
        String value = name == null ? "" : name.trim();
        if (value.isEmpty()) {
            throw BizException.badRequest("名称不能为空");
        }
        if (value.length() > 128) {
            throw BizException.badRequest("名称不能超过 128 字符");
        }
        return value;
    }

    private String normalizeTags(List<String> tags) {
        if (tags == null || tags.isEmpty()) {
            return null;
        }
        String joined = tags.stream()
                .filter(tag -> tag != null && !tag.isBlank())
                .map(String::trim)
                .distinct()
                .reduce((a, b) -> a + "," + b)
                .orElse("");
        if (joined.isEmpty()) {
            return null;
        }
        if (joined.length() > TAGS_MAX_LENGTH) {
            throw BizException.badRequest("标签总长度不能超过 256 字符");
        }
        return joined;
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private Responses.CapabilityVO toVO(Capability capability) {
        JsonNode meta = null;
        if (capability.getMetaJson() != null && !capability.getMetaJson().isBlank()) {
            try {
                meta = objectMapper.readTree(capability.getMetaJson());
            } catch (Exception ignored) {
                // 存量脏数据不影响列表展示
            }
        }
        List<String> tags = capability.getTags() == null || capability.getTags().isBlank()
                ? List.of()
                : Arrays.stream(capability.getTags().split(","))
                        .map(String::trim)
                        .filter(tag -> !tag.isEmpty())
                        .toList();
        return new Responses.CapabilityVO(
                capability.getId(),
                capability.getType(),
                capability.getName(),
                capability.getSummary(),
                capability.getDescription(),
                capability.getSourceUrl(),
                capability.getInstallCommand(),
                capability.getContent(),
                meta,
                tags,
                capability.getStatus(),
                Integer.valueOf(1).equals(capability.getFavorite()),
                capability.getSourcePath(),
                capability.getLastInstallTarget(),
                capability.getLastInstalledAt(),
                capability.getLastUsedAt(),
                capability.getCreatedAt(),
                capability.getUpdatedAt());
    }
}
