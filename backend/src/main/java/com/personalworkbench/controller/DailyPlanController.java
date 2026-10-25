package com.personalworkbench.controller;

import com.personalworkbench.common.Result;
import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.service.ReminderService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/daily-plans")
@RequiredArgsConstructor
public class DailyPlanController {

    private final ReminderService reminderService;

    /** 今日计划；早上计划缺失会懒生成（兜住服务器重启错过 9:00） */
    @GetMapping("/today")
    public Result<Responses.DailyPlanTodayVO> today() {
        return Result.ok(reminderService.getToday());
    }

    /** 手动强制重算（测试/补跑用），kind: morning | evening */
    @PostMapping("/generate/{kind}")
    public Result<Responses.DailyPlanVO> generate(@PathVariable String kind) {
        return Result.ok(reminderService.generate(kind));
    }
}
