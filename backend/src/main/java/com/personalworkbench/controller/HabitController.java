package com.personalworkbench.controller;

import com.personalworkbench.common.Result;
import com.personalworkbench.dto.req.Requests;
import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.service.HabitService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 习惯打卡接口：习惯增删 + 每日打卡/取消 + 看板聚合
 */
@RestController
@RequestMapping("/api/habits")
public class HabitController {

    private final HabitService habitService;

    public HabitController(HabitService habitService) {
        this.habitService = habitService;
    }

    /** 习惯看板列表（含 checkedToday/streak/monthCount/近 84 天 heatmap），按创建时间升序 */
    @GetMapping
    public Result<List<Responses.HabitVO>> list() {
        return Result.ok(habitService.list());
    }

    /** 创建习惯（name 非空；color 取 8 色盘，缺省 gray） */
    @PostMapping
    public Result<Responses.HabitVO> create(@Valid @RequestBody Requests.HabitCreateRequest request) {
        return Result.ok(habitService.create(request));
    }

    /** 删除习惯（逻辑删） */
    @PostMapping("/{id}/delete")
    public Result<Void> remove(@PathVariable Long id) {
        habitService.remove(id);
        return Result.ok();
    }

    /** 打卡 done/skip（upsert，date=yyyy-MM-dd，intensity 1-5 可空），返回该日期最新状态 */
    @PostMapping("/{id}/checkin")
    public Result<Responses.HabitCheckinResp> checkin(@PathVariable Long id,
                                                      @Valid @RequestBody Requests.HabitCheckinRequest request) {
        return Result.ok(habitService.checkin(id, request));
    }

    /** 取消某日记录（done/skip 均清除），返回该日期最新状态 */
    @PostMapping("/{id}/uncheck")
    public Result<Responses.HabitCheckinResp> uncheck(@PathVariable Long id,
                                                      @Valid @RequestBody Requests.HabitToggleRequest request) {
        return Result.ok(habitService.uncheck(id, request));
    }

    /** 统计四件套：强度折线 / streak / 周几频率 / 月历矩阵（month=yyyy-MM，可空=本月） */
    @GetMapping("/{id}/stats")
    public Result<Responses.HabitStatsVO> stats(@PathVariable Long id,
                                                @RequestParam(required = false) String month) {
        return Result.ok(habitService.stats(id, month));
    }
}
