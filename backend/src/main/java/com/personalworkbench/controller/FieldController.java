package com.personalworkbench.controller;

import com.personalworkbench.common.Result;
import com.personalworkbench.dto.req.Requests;
import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.service.FieldService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class FieldController {

    private final FieldService fieldService;

    public FieldController(FieldService fieldService) {
        this.fieldService = fieldService;
    }

    @GetMapping("/api/projects/{pid}/fields")
    public Result<List<Responses.FieldVO>> list(@PathVariable Long pid) {
        return Result.ok(fieldService.list(pid));
    }

    @PostMapping("/api/projects/{pid}/fields")
    public Result<Responses.FieldVO> create(@PathVariable Long pid,
                                            @Valid @RequestBody Requests.FieldCreateRequest request) {
        return Result.ok(fieldService.create(pid, request));
    }

    @PutMapping("/api/fields/{id}")
    public Result<Responses.FieldVO> update(@PathVariable Long id,
                                            @Valid @RequestBody Requests.FieldUpdateRequest request) {
        return Result.ok(fieldService.update(id, request));
    }

    @PostMapping("/api/fields/{id}/move")
    public Result<Void> move(@PathVariable Long id,
                             @Valid @RequestBody Requests.FieldMoveRequest request) {
        fieldService.move(id, request.afterFieldId());
        return Result.ok();
    }

    @DeleteMapping("/api/fields/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        fieldService.delete(id);
        return Result.ok();
    }
}
