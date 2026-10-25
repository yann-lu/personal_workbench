package com.personalworkbench.controller;

import com.personalworkbench.common.Result;
import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.service.PomodoroService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 专注只读查询端点：两条路径前缀（/api/projects、/api/pomodoros）都超出
 * 现有 PomodoroController 类级 @RequestMapping("/api/pomodoros") 的前缀范围，
 * 单独开 @RequestMapping("/api") 的查询类 controller，避免改动既有类级映射。
 * 口径与统计页 stats 一致：只计 status=2 的完成会话，时长取 actual_seconds。
 */
@RestController
@RequestMapping("/api")
public class PomodoroQueryController {

    private final PomodoroService pomodoroService;

    public PomodoroQueryController(PomodoroService pomodoroService) {
        this.pomodoroService = pomodoroService;
    }

    /** 某项目下全部任务的专注聚合（全历史，只计完成会话），按秒数降序、任务 ID 升序 */
    @GetMapping("/projects/{pid}/focus-summary")
    public Result<List<Responses.FocusSummaryVO>> focusSummary(@PathVariable("pid") Long projectId) {
        return Result.ok(pomodoroService.focusSummary(projectId));
    }

    /** 某任务的专注聚合与会话明细（只计完成会话），明细按开始时间倒序 */
    @GetMapping("/pomodoros/by-task/{taskId}")
    public Result<Responses.TaskFocusVO> byTask(@PathVariable Long taskId) {
        return Result.ok(pomodoroService.byTask(taskId));
    }
}
