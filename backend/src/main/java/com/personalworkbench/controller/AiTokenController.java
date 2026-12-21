package com.personalworkbench.controller;

import com.personalworkbench.common.Result;
import com.personalworkbench.dto.req.AiTokenCreateRequest;
import com.personalworkbench.dto.resp.AiTokenCreatedResponse;
import com.personalworkbench.dto.resp.AiTokenSummaryResponse;
import com.personalworkbench.service.ApiTokenService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * AI 专用 API 令牌管理（需用户 JWT 登录，不可使用 API 令牌调用）。
 */
@RestController
@RequestMapping("/api/ai/tokens")
@RequiredArgsConstructor
public class AiTokenController {
    private final ApiTokenService apiTokenService;

    @PostMapping
    public Result<AiTokenCreatedResponse> create(@Valid @RequestBody AiTokenCreateRequest request) {
        return Result.ok(apiTokenService.create(request));
    }

    @GetMapping
    public Result<List<AiTokenSummaryResponse>> list() {
        return Result.ok(apiTokenService.list());
    }

    @PostMapping("/{id}/revoke")
    public Result<Void> revoke(@PathVariable Long id) {
        apiTokenService.revoke(id);
        return Result.ok();
    }
}