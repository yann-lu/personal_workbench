package com.personalworkbench.controller;

import com.personalworkbench.common.Result;
import com.personalworkbench.dto.req.Requests;
import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.entity.Task;
import com.personalworkbench.service.TaskContentService;
import com.personalworkbench.service.TaskService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TaskController {

    private final TaskService taskService;
    private final TaskContentService contentService;

    public TaskController(TaskService taskService, TaskContentService contentService) {
        this.taskService = taskService;
        this.contentService = contentService;
    }

    @GetMapping("/api/projects/{pid}/tasks")
    public Result<java.util.List<Responses.TaskRowVO>> list(@PathVariable Long pid,
                                                   @RequestParam(required = false) Long viewId) {
        return Result.ok(taskService.listTasks(pid, viewId).getTasks());
    }

    @PostMapping("/api/projects/{pid}/tasks")
    public Result<Responses.TaskRowVO> create(@PathVariable Long pid,
                                              @Valid @RequestBody Requests.TaskCreateRequest request) {
        return Result.ok(taskService.createTask(pid, request));
    }

    @PutMapping("/api/tasks/{id}")
    public Result<Task> update(@PathVariable Long id,
                               @Valid @RequestBody Requests.TaskUpdateRequest request) {
        return Result.ok(taskService.updateTask(id, request));
    }

    @PatchMapping("/api/tasks/{id}/fields/{fieldId}")
    public Result<Responses.FieldValuePatchResponse> patchField(
            @PathVariable Long id,
            @PathVariable Long fieldId,
            @RequestBody Requests.FieldValuePatchRequest request) {
        return Result.ok(taskService.patchField(id, fieldId, request.value()));
    }

    @PostMapping("/api/tasks/move")
    public Result<Void> move(@Valid @RequestBody Requests.MoveTaskRequest request) {
        taskService.move(request);
        return Result.ok();
    }

    @DeleteMapping("/api/tasks/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        taskService.deleteTask(id);
        return Result.ok();
    }

    @GetMapping("/api/tasks/{id}/content")
    public Result<Responses.ContentVO> getContent(@PathVariable Long id) {
        return Result.ok(contentService.get(id));
    }

    @PutMapping("/api/tasks/{id}/content")
    public Result<Responses.ContentVO> saveContent(
            @PathVariable Long id,
            @Valid @RequestBody Requests.ContentSaveRequest request) {
        return Result.ok(contentService.save(id, request));
    }
}
