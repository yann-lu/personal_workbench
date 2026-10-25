package com.personalworkbench.controller;

import com.personalworkbench.common.Result;
import com.personalworkbench.dto.req.Requests;
import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.service.AnalyticsService;
import com.personalworkbench.service.JournalService;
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
 * 复盘模块：数据分析、日记与周报。
 * 条目详情走 /entry/{id}（而非 /{id}），避免与 /context、/week-draft 固定路径产生歧义。
 */
@RestController
@RequestMapping("/api/journal")
public class JournalController {

    private final JournalService journalService;
    private final AnalyticsService analyticsService;

    public JournalController(JournalService journalService,
                             AnalyticsService analyticsService) {
        this.journalService = journalService;
        this.analyticsService = analyticsService;
    }

    /** 复盘分析聚合：range=week/month/quarter/year，anchor=yyyy-MM-dd（可空=今天） */
    @GetMapping("/analytics")
    public Result<Responses.AnalyticsVO> analytics(@RequestParam String range,
                                                    @RequestParam(required = false) String anchor) {
        return Result.ok(analyticsService.analytics(range, anchor));
    }

    /** 当月条目列表（不含正文）：kind=daily/weekly，month=yyyy-MM */
    @GetMapping
    public Result<List<Responses.JournalItemVO>> list(@RequestParam String kind,
                                                      @RequestParam String month) {
        return Result.ok(journalService.list(kind, month));
    }

    /** 条目详情（含正文） */
    @GetMapping("/entry/{id}")
    public Result<Responses.JournalDetailVO> get(@PathVariable Long id) {
        return Result.ok(journalService.get(id));
    }

    /** 日记页当日上下文：当天完成任务 + 专注汇总（date=yyyy-MM-dd） */
    @GetMapping("/context")
    public Result<Responses.JournalContextVO> context(@RequestParam String date) {
        return Result.ok(journalService.context(date));
    }

    /** 周报草稿聚合（start=所在周周一 yyyy-MM-dd） */
    @GetMapping("/week-draft")
    public Result<Responses.JournalWeekDraftVO> weekDraft(@RequestParam String start) {
        return Result.ok(journalService.weekDraft(start));
    }

    /** 保存条目（upsert）：同 kind+entryDate 覆盖 */
    @PostMapping
    public Result<Responses.JournalDetailVO> upsert(@Valid @RequestBody Requests.JournalUpsertRequest request) {
        return Result.ok(journalService.upsert(request));
    }
}
