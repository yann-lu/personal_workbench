package com.personalworkbench.controller;

import com.personalworkbench.common.Result;
import com.personalworkbench.dto.req.Requests;
import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.service.ViewService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class ViewController {

    private final ViewService viewService;

    public ViewController(ViewService viewService) {
        this.viewService = viewService;
    }

    @GetMapping("/api/projects/{pid}/views")
    public Result<List<Responses.ViewVO>> list(@PathVariable Long pid) {
        return Result.ok(viewService.list(pid));
    }

    @PostMapping("/api/projects/{pid}/views")
    public Result<Responses.ViewVO> create(@PathVariable Long pid,
                                           @Valid @RequestBody Requests.ViewCreateRequest request) {
        return Result.ok(viewService.create(pid, request));
    }

    @PutMapping("/api/views/{id}")
    public Result<Responses.ViewVO> update(@PathVariable Long id,
                                           @Valid @RequestBody Requests.ViewUpdateRequest request) {
        return Result.ok(viewService.update(id, request));
    }

    // POST 而非 DELETE：公司出口网络封禁 DELETE 方法
    @PostMapping("/api/views/{id}/delete")
    public Result<Void> delete(@PathVariable Long id) {
        viewService.delete(id);
        return Result.ok();
    }
}
