package com.personalworkbench.controller;

import com.personalworkbench.common.Result;
import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.service.TodayService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 今日视图：跨项目聚合逾期与今日到期的未完成任务。
 */
@RestController
@RequestMapping("/api/today")
public class TodayController {

    private final TodayService todayService;

    public TodayController(TodayService todayService) {
        this.todayService = todayService;
    }

    /** GET /api/today — 返回 {overdue: 逾期未完成, today: 今日到期未完成} 两组任务 */
    @GetMapping
    public Result<Responses.TodayVO> today() {
        return Result.ok(todayService.today());
    }
}
