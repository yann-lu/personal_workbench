package com.personalworkbench.service;

import com.personalworkbench.common.BizException;
import com.personalworkbench.dto.req.LearningPlanGenerateRequest;
import com.personalworkbench.dto.req.LearningPlanSaveRequest;
import com.personalworkbench.dto.req.LearningPlanStepInput;
import com.personalworkbench.dto.resp.LearningPlanResponse;
import com.personalworkbench.dto.resp.LearningPlanStatusResponse;
import com.personalworkbench.dto.resp.LearningPlanStepResponse;
import com.personalworkbench.mapper.LearningPlanMapper;
import com.personalworkbench.mapper.LearningPlanRow;
import com.personalworkbench.mapper.LearningPlanStepRow;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 一句话学习计划：AI 只生成预览，用户改动并确认后才落库。
 *
 * <p>新计划不依赖项目或任务，不向今日任务/项目灌入内容；旧
 * {@code learning_track} 接口和数据保持原样。
 *
 * @author luyan
 */
@Service
@RequiredArgsConstructor
public class LearningPlanService {
    private static final int MIN_STEPS = 1;
    private static final int MAX_STEPS = 8;
    private static final int MAX_GOAL = 1000;
    private static final int MAX_TITLE = 120;
    private static final int MAX_SUMMARY = 500;
    private static final int MAX_BASE = 300;
    private static final int MAX_ACTION = 1000;
    private static final int MAX_ACCEPTANCE = 600;

    private final LearningPlanMapper mapper;
    private final LearningPlanAiGateway gateway;

    private static String now() {
        return LocalDateTime.now(FieldValueCodec.ZONE).toString();
    }

    public LearningPlanStatusResponse status() {
        return new LearningPlanStatusResponse(gateway.isConfigured(), gateway.model());
    }

    public LearningPlanResponse generate(LearningPlanGenerateRequest request) {
        LearningPlanGenerateRequest valid = validGenerate(request);
        return gateway.generate(valid);
    }

    @Transactional(readOnly = true)
    public List<LearningPlanResponse> list() {
        return mapper.listPlans().stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public LearningPlanResponse get(Long id) {
        return toResponse(requirePlan(id));
    }

    @Transactional
    public LearningPlanResponse save(LearningPlanSaveRequest request) {
        LearningPlanSaveRequest valid = validSave(request);
        String timestamp = now();
        Long planId = mapper.insertPlan(valid.title().trim(), valid.goal().trim(),
                trimToNull(valid.summary()), trimToNull(valid.base()), valid.dailyMinutes(),
                trimToNull(valid.model()), timestamp);
        int order = 0;
        for (LearningPlanStepInput step : valid.steps()) {
            mapper.insertStep(planId, order++, step.title().trim(), step.action().trim(),
                    step.acceptance().trim(), timestamp);
        }
        return get(planId);
    }

    @Transactional
    public void delete(Long id) {
        requirePlan(id);
        mapper.deletePlan(id, now());
    }

    @Transactional
    public LearningPlanResponse completeStep(Long planId, Long stepId) {
        requirePlan(planId);
        requireStep(planId, stepId);
        String timestamp = now();
        mapper.completeStep(stepId, timestamp);
        mapper.touchPlan(planId, timestamp);
        return get(planId);
    }

    @Transactional
    public LearningPlanResponse reopenStep(Long planId, Long stepId) {
        requirePlan(planId);
        requireStep(planId, stepId);
        String timestamp = now();
        mapper.reopenStep(stepId, timestamp);
        mapper.touchPlan(planId, timestamp);
        return get(planId);
    }

    private LearningPlanRow requirePlan(Long id) {
        LearningPlanRow plan = mapper.getPlan(id);
        if (plan == null) {
            throw BizException.notFound("学习计划不存在");
        }
        return plan;
    }

    private void requireStep(Long planId, Long stepId) {
        if (mapper.getStep(planId, stepId) == null) {
            throw BizException.notFound("学习步骤不存在");
        }
    }

    private LearningPlanResponse toResponse(LearningPlanRow plan) {
        List<LearningPlanStepResponse> steps = mapper.listSteps(plan.id()).stream()
                .map(step -> new LearningPlanStepResponse(step.id(), step.title(), step.action(),
                        step.acceptance(), step.completedAt() != null, step.completedAt()))
                .toList();
        int completed = (int) steps.stream().filter(LearningPlanStepResponse::done).count();
        return new LearningPlanResponse(plan.id(), plan.title(), plan.goal(), plan.summary(),
                plan.base(), plan.dailyMinutes(), plan.model(), completed, steps.size(), steps,
                plan.createdAt(), plan.updatedAt());
    }

    private static LearningPlanGenerateRequest validGenerate(LearningPlanGenerateRequest request) {
        if (request == null) {
            throw BizException.badRequest("请输入想学的目标");
        }
        String goal = required(request.goal(), MAX_GOAL, "学习目标");
        String base = optional(request.base(), MAX_BASE, "当前基础");
        if (request.dailyMinutes() != null
                && (request.dailyMinutes() < 5 || request.dailyMinutes() > 240)) {
            throw BizException.badRequest("每天学习时间应为 5 到 240 分钟");
        }
        return new LearningPlanGenerateRequest(goal, base, request.dailyMinutes());
    }

    private static LearningPlanSaveRequest validSave(LearningPlanSaveRequest request) {
        if (request == null) {
            throw BizException.badRequest("学习计划不能为空");
        }
        String title = required(request.title(), MAX_TITLE, "计划标题");
        String goal = required(request.goal(), MAX_GOAL, "学习目标");
        String summary = optional(request.summary(), MAX_SUMMARY, "计划说明");
        String base = optional(request.base(), MAX_BASE, "当前基础");
        String model = optional(request.model(), 128, "模型名称");
        if (request.dailyMinutes() != null
                && (request.dailyMinutes() < 5 || request.dailyMinutes() > 240)) {
            throw BizException.badRequest("每天学习时间应为 5 到 240 分钟");
        }
        if (request.steps() == null || request.steps().size() < MIN_STEPS
                || request.steps().size() > MAX_STEPS) {
            throw BizException.badRequest("学习步骤应为 1 到 8 步");
        }
        List<LearningPlanStepInput> steps = new ArrayList<>();
        for (LearningPlanStepInput step : request.steps()) {
            if (step == null) {
                throw BizException.badRequest("学习步骤不能为空");
            }
            steps.add(new LearningPlanStepInput(
                    required(step.title(), MAX_TITLE, "步骤标题"),
                    required(step.action(), MAX_ACTION, "要做什么"),
                    required(step.acceptance(), MAX_ACCEPTANCE, "如何验收")));
        }
        return new LearningPlanSaveRequest(title, goal, summary, base, request.dailyMinutes(),
                model, List.copyOf(steps));
    }

    private static String required(String value, int max, String label) {
        String trimmed = trimToNull(value);
        if (trimmed == null) {
            throw BizException.badRequest(label + "不能为空");
        }
        if (trimmed.length() > max) {
            throw BizException.badRequest(label + "不能超过 " + max + " 字符");
        }
        return trimmed;
    }

    private static String optional(String value, int max, String label) {
        String trimmed = trimToNull(value);
        if (trimmed != null && trimmed.length() > max) {
            throw BizException.badRequest(label + "不能超过 " + max + " 字符");
        }
        return trimmed;
    }

    private static String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
