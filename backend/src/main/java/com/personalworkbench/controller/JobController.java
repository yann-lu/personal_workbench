package com.personalworkbench.controller;

import com.personalworkbench.common.Result;
import com.personalworkbench.dto.req.Requests;
import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.service.JobService;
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
 * 求职投递记录接口：投递记录增删改查（看板按 stage 分列、拖拽换阶段由前端基于全量更新实现）
 */
@RestController
@RequestMapping("/api/jobs")
public class JobController {

    private final JobService jobService;

    public JobController(JobService jobService) {
        this.jobService = jobService;
    }

    /** 投递记录列表：按更新时间降序，前端按 stage 分列 */
    @GetMapping
    public Result<List<Responses.JobVO>> list() {
        return Result.ok(jobService.list());
    }

    /** 新增投递记录（stage 缺省 applied；appliedAt 缺省今天） */
    @PostMapping
    public Result<Responses.JobVO> create(@Valid @RequestBody Requests.JobCreateRequest request) {
        return Result.ok(jobService.create(request));
    }

    /** 全量更新投递记录（可空字段透传清空；拖拽换阶段传全量卡片数据） */
    @PutMapping("/{id}")
    public Result<Responses.JobVO> update(@PathVariable Long id,
                                          @Valid @RequestBody Requests.JobUpdateRequest request) {
        return Result.ok(jobService.update(id, request));
    }

    /** 删除投递记录（逻辑删） */
    @PostMapping("/{id}/delete")
    public Result<Void> remove(@PathVariable Long id) {
        jobService.remove(id);
        return Result.ok();
    }
}
