package com.personalworkbench.controller;

import com.personalworkbench.common.Result;
import com.personalworkbench.dto.req.Requests;
import com.personalworkbench.entity.Project;
import com.personalworkbench.service.ProjectService;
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

@RestController
@RequestMapping("/api/projects")
public class ProjectController {

    private final ProjectService projectService;

    public ProjectController(ProjectService projectService) {
        this.projectService = projectService;
    }

    @GetMapping
    public Result<List<Project>> list(@RequestParam(required = false) Boolean archived) {
        return Result.ok(projectService.list(archived));
    }

    @PostMapping
    public Result<Project> create(@Valid @RequestBody Requests.ProjectCreateRequest request) {
        return Result.ok(projectService.create(request));
    }

    @PutMapping("/{id}")
    public Result<Project> update(@PathVariable Long id,
                                  @Valid @RequestBody Requests.ProjectUpdateRequest request) {
        return Result.ok(projectService.update(id, request));
    }

    @PostMapping("/{id}/archive")
    public Result<Project> archive(@PathVariable Long id,
                                   @Valid @RequestBody Requests.ArchiveRequest request) {
        return Result.ok(projectService.setArchived(id, request.archived()));
    }

    // POST 而非 DELETE：公司出口网络封禁 DELETE 方法
    @PostMapping("/{id}/delete")
    public Result<Void> delete(@PathVariable Long id) {
        projectService.delete(id);
        return Result.ok();
    }
}
