package com.personalworkbench.controller;

import com.personalworkbench.common.Result;
import com.personalworkbench.dto.req.Requests;
import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.service.ProblemService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 刷题记录接口：题目增删改查 + 统计 + 重刷队列复盘顺延
 */
@RestController
@RequestMapping("/api/problems")
public class ProblemController {

    private final ProblemService problemService;

    public ProblemController(ProblemService problemService) {
        this.problemService = problemService;
    }

    /** 题目列表：scope=all（缺省）全部题目按刷题日期降序；review=待重刷队列（next_review_at ≤ 今天）按下次重刷日期升序 */
    @GetMapping
    public Result<List<Responses.ProblemVO>> list(@RequestParam(required = false) String scope) {
        return Result.ok(problemService.list(scope));
    }

    /** 统计行：total=累计题数 weekCount=本周新刷（周一起） dueCount=待重刷数 */
    @GetMapping("/stats")
    public Result<Responses.ProblemStatsVO> stats() {
        return Result.ok(problemService.stats());
    }

    /** 录入题目（solvedAt 缺省今天；nextReviewAt 可空=不进重刷队列） */
    @PostMapping
    public Result<Responses.ProblemVO> create(@Valid @RequestBody Requests.ProblemCreateRequest request) {
        return Result.ok(problemService.create(request));
    }

    /** 全量更新题目（前端表单传全字段，可空字段透传清空；solvedAt 必填） */
    @PutMapping("/{id}")
    public Result<Responses.ProblemVO> update(@PathVariable Long id,
                                              @Valid @RequestBody Requests.ProblemUpdateRequest request) {
        return Result.ok(problemService.update(id, request));
    }

    /** 删除题目（逻辑删） */
    @PostMapping("/{id}/delete")
    public Result<Void> remove(@PathVariable Long id) {
        problemService.remove(id);
        return Result.ok();
    }

    /** 复盘一次：review_count+1，下次重刷日期 = 今天 + 固定间隔序列（1/3/7/14/30 天） */
    @PostMapping("/{id}/review")
    public Result<Responses.ProblemReviewResp> review(@PathVariable Long id) {
        return Result.ok(problemService.review(id));
    }
}
