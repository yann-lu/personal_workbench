package com.personalworkbench.controller;

import com.personalworkbench.common.Result;
import com.personalworkbench.dto.req.Requests;
import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.service.StandaloneTaskService;
import com.personalworkbench.service.TodayService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 今日视图：跨项目聚合逾期与今日到期的未完成任务。
 */
@RestController
@RequestMapping("/api/today")
public class TodayController {

    private final TodayService todayService;
    private final StandaloneTaskService standaloneTaskService;

    public TodayController(TodayService todayService, StandaloneTaskService standaloneTaskService) {
        this.todayService = todayService;
        this.standaloneTaskService = standaloneTaskService;
    }

    /** GET /api/today — 返回 {overdue: 逾期未完成, today: 今日到期未完成} 两组任务 */
    @GetMapping
    public Result<Responses.TodayVO> today() {
        return Result.ok(todayService.today());
    }

    @PostMapping("/standalone")
    public Result<Responses.StandaloneTaskVO> createStandalone(
            @Valid @RequestBody Requests.StandaloneTaskRequest request) {
        return Result.ok(standaloneTaskService.create(request));
    }

    @PutMapping("/standalone/{id}")
    public Result<Responses.StandaloneTaskVO> updateStandalone(@PathVariable Long id,
            @Valid @RequestBody Requests.StandaloneTaskRequest request) {
        return Result.ok(standaloneTaskService.update(id, request));
    }

    @PostMapping("/standalone/{id}/complete")
    public Result<Responses.StandaloneTaskVO> completeStandalone(@PathVariable Long id) {
        return Result.ok(standaloneTaskService.complete(id));
    }

    @PostMapping("/standalone/{id}/reopen")
    public Result<Responses.StandaloneTaskVO> reopenStandalone(@PathVariable Long id) {
        return Result.ok(standaloneTaskService.reopen(id));
    }

    @PostMapping("/standalone/{id}/convert")
    public Result<Responses.StandaloneConvertResp> convertStandalone(@PathVariable Long id,
            @Valid @RequestBody Requests.StandaloneConvertRequest request) {
        return Result.ok(standaloneTaskService.convert(id, request.projectId()));
    }
}
