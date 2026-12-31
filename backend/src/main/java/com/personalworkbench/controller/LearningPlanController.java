package com.personalworkbench.controller;

import com.personalworkbench.common.Result;
import com.personalworkbench.dto.req.LearningPlanGenerateRequest;
import com.personalworkbench.dto.req.LearningPlanSaveRequest;
import com.personalworkbench.dto.resp.LearningPlanResponse;
import com.personalworkbench.dto.resp.LearningPlanStatusResponse;
import com.personalworkbench.service.LearningPlanService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 一句话学习计划接口：预览生成、确认保存与实际步骤进度。
 *
 * @author luyan
 */
@RestController
@RequestMapping("/api/learning-plans")
@RequiredArgsConstructor
public class LearningPlanController {
    private final LearningPlanService service;

    @GetMapping("/status")
    public Result<LearningPlanStatusResponse> status() {
        return Result.ok(service.status());
    }

    @GetMapping
    public Result<List<LearningPlanResponse>> list() {
        return Result.ok(service.list());
    }

    @GetMapping("/{id}")
    public Result<LearningPlanResponse> get(@PathVariable Long id) {
        return Result.ok(service.get(id));
    }

    @PostMapping("/generate")
    public Result<LearningPlanResponse> generate(@Valid @RequestBody LearningPlanGenerateRequest request) {
        return Result.ok(service.generate(request));
    }

    @PostMapping
    public Result<LearningPlanResponse> save(@Valid @RequestBody LearningPlanSaveRequest request) {
        return Result.ok(service.save(request));
    }

    @PostMapping("/{id}/delete")
    public Result<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return Result.ok();
    }

    @PostMapping("/{planId}/steps/{stepId}/complete")
    public Result<LearningPlanResponse> complete(@PathVariable Long planId, @PathVariable Long stepId) {
        return Result.ok(service.completeStep(planId, stepId));
    }

    @PostMapping("/{planId}/steps/{stepId}/reopen")
    public Result<LearningPlanResponse> reopen(@PathVariable Long planId, @PathVariable Long stepId) {
        return Result.ok(service.reopenStep(planId, stepId));
    }
}
