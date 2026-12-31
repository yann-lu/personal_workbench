package com.personalworkbench.controller;

import com.personalworkbench.common.Result;
import com.personalworkbench.dto.req.V2Requests;
import com.personalworkbench.dto.resp.V2Responses;
import com.personalworkbench.service.V2Service;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * V2 学习关联与 TraceBot 人工闭环接口。
 *
 * @author luyan
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class V2Controller {
    private final V2Service service;

    @GetMapping("/tracebot/config")
    public Result<V2Responses.TraceBotConfigResponse> traceBotConfig() {
        return Result.ok(service.getTraceBotConfig());
    }

    @PutMapping("/tracebot/config")
    public Result<V2Responses.TraceBotConfigResponse> saveTraceBotConfig(
            @Valid @RequestBody V2Requests.TraceBotConfigRequest request) {
        return Result.ok(service.saveTraceBotConfig(request));
    }

    @GetMapping("/issues/{id}/tracebot-preview")
    public Result<V2Responses.TraceBotPreviewResponse> traceBotPreview(@PathVariable Long id) {
        return Result.ok(service.traceBotPreview(id));
    }

    @PostMapping("/issues/{id}/tracebot/backfill")
    public Result<V2Responses.TraceBotBackfillResponse> backfill(@PathVariable Long id,
            @Valid @RequestBody V2Requests.TraceBotBackfillRequest request) {
        return Result.ok(service.backfillIssue(id, request));
    }

    @GetMapping("/issues/{id}/tracebot/records")
    public Result<List<V2Responses.TraceBotRecordResponse>> traceBotRecords(@PathVariable Long id) {
        return Result.ok(service.listTraceRecords(id));
    }

    @GetMapping("/learning-tracks")
    public Result<List<V2Responses.LearningTrackResponse>> learningTracks() {
        return Result.ok(service.listLearningTracks());
    }

    @PostMapping("/learning-tracks")
    public Result<V2Responses.LearningTrackResponse> createLearningTrack(
            @Valid @RequestBody V2Requests.LearningTrackRequest request) {
        return Result.ok(service.createLearningTrack(request));
    }

    @PutMapping("/learning-tracks/{id}")
    public Result<V2Responses.LearningTrackResponse> updateLearningTrack(@PathVariable Long id,
            @Valid @RequestBody V2Requests.LearningTrackRequest request) {
        return Result.ok(service.updateLearningTrack(id, request));
    }

    @PostMapping("/learning-tracks/{id}/delete")
    public Result<Void> deleteLearningTrack(@PathVariable Long id) {
        service.deleteLearningTrack(id);
        return Result.ok();
    }
}
