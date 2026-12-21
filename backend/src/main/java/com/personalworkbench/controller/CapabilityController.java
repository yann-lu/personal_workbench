package com.personalworkbench.controller;

import com.personalworkbench.common.Result;
import com.personalworkbench.dto.req.Requests;
import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.service.CapabilityService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 能力库接口：MCP / Skill / Function Calling 的统一记录与维护。
 *
 * <p>本地扫描、安装由桌面壳完成；本接口只维护云端数据。
 */
@RestController
@RequestMapping("/api/capabilities")
public class CapabilityController {

    private final CapabilityService capabilityService;

    public CapabilityController(CapabilityService capabilityService) {
        this.capabilityService = capabilityService;
    }

    /** 全量列表（收藏优先、最近更新） */
    @GetMapping
    public Result<List<Responses.CapabilityVO>> list() {
        return Result.ok(capabilityService.list());
    }

    /** 条目详情 */
    @GetMapping("/{id}")
    public Result<Responses.CapabilityVO> get(@PathVariable Long id) {
        return Result.ok(capabilityService.get(id));
    }

    /** 新建条目 */
    @PostMapping
    public Result<Responses.CapabilityVO> create(@Valid @RequestBody Requests.CapabilityUpsertRequest request) {
        return Result.ok(capabilityService.create(request));
    }

    /** 全量更新条目 */
    @PutMapping("/{id}")
    public Result<Responses.CapabilityVO> update(@PathVariable Long id,
                                                 @Valid @RequestBody Requests.CapabilityUpsertRequest request) {
        return Result.ok(capabilityService.update(id, request));
    }

    /** 逻辑删除条目 */
    @PostMapping("/{id}/delete")
    public Result<Void> remove(@PathVariable Long id) {
        capabilityService.remove(id);
        return Result.ok();
    }

    /** 批量逻辑删除，返回实际删除条数 */
    @PostMapping("/batch-delete")
    public Result<Integer> batchDelete(@Valid @RequestBody Requests.CapabilityBatchDeleteRequest request) {
        return Result.ok(capabilityService.removeBatch(request.ids()));
    }

    /** 切换收藏 */
    @PostMapping("/{id}/favorite")
    public Result<Responses.CapabilityVO> favorite(@PathVariable Long id) {
        return Result.ok(capabilityService.toggleFavorite(id));
    }

    /** 记录一次本地安装目标 */
    @PostMapping("/{id}/installed")
    public Result<Responses.CapabilityVO> installed(@PathVariable Long id,
                                                    @Valid @RequestBody Requests.CapabilityInstalledRequest request) {
        return Result.ok(capabilityService.markInstalled(id, request.target()));
    }

    /** 批量导入（type + name 去重） */
    @PostMapping("/import")
    public Result<Responses.CapabilityImportResult> importBatch(
            @Valid @RequestBody Requests.CapabilityImportRequest request) {
        return Result.ok(capabilityService.importBatch(request));
    }
}
