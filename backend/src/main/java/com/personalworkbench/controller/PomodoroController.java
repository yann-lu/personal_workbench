package com.personalworkbench.controller;

import com.personalworkbench.common.Result;
import com.personalworkbench.common.UserContext;
import com.personalworkbench.dto.req.Requests;
import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.service.PomodoroService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/pomodoros")
public class PomodoroController {

    private final PomodoroService pomodoroService;

    public PomodoroController(PomodoroService pomodoroService) {
        this.pomodoroService = pomodoroService;
    }

    @PostMapping
    public Result<Responses.PomodoroSessionResp> start(@Valid @RequestBody Requests.PomodoroStartRequest request) {
        return Result.ok(pomodoroService.start(UserContext.getUserId(), request));
    }

    /** 手动补录一条已完成专注（mode=3，不经计时器），同口径进统计 */
    @PostMapping("/manual")
    public Result<Responses.PomodoroSessionResp> createManual(
            @Valid @RequestBody Requests.PomodoroManualCreateRequest request) {
        return Result.ok(pomodoroService.createManual(UserContext.getUserId(), request));
    }

    @GetMapping("/active")
    public Result<Responses.PomodoroSessionResp> active() {
        return Result.ok(pomodoroService.getActive(UserContext.getUserId()));
    }

    @PostMapping("/{id}/pause")
    public Result<Responses.PomodoroSessionResp> pause(@PathVariable Long id) {
        return Result.ok(pomodoroService.pause(UserContext.getUserId(), id));
    }

    @PostMapping("/{id}/resume")
    public Result<Responses.PomodoroSessionResp> resume(@PathVariable Long id) {
        return Result.ok(pomodoroService.resume(UserContext.getUserId(), id));
    }

    @PostMapping("/{id}/finish")
    public Result<Responses.PomodoroSessionResp> finish(@PathVariable Long id,
                                                        @Valid @RequestBody Requests.PomodoroFinishRequest request) {
        return Result.ok(pomodoroService.finish(UserContext.getUserId(), id, request.status()));
    }

    @GetMapping("/page")
    public Result<Responses.PomodoroSessionPageResp> page(@RequestParam(defaultValue = "1") int page,
                                                          @RequestParam(defaultValue = "20") int size,
                                                          @RequestParam(required = false) Integer mode,
                                                          @RequestParam(required = false) Integer status,
                                                          @RequestParam(required = false)
                                                          @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                          @RequestParam(required = false)
                                                          @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return Result.ok(pomodoroService.page(UserContext.getUserId(), page, size, mode, status, from, to));
    }

    /** 统计页聚合数据：range 控制时间范围（today/week/month/last30/last90/all，默认 week），只计完成会话 */
    @GetMapping("/stats")
    public Result<Responses.PomodoroStatsResp> stats(@RequestParam(defaultValue = "week") String range) {
        return Result.ok(pomodoroService.stats(UserContext.getUserId(), range));
    }
}
