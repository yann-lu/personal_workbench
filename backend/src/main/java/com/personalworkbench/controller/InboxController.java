package com.personalworkbench.controller;

import com.personalworkbench.common.Result;
import com.personalworkbench.dto.req.Requests;
import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.service.InboxService;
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
 * 收件箱（捕获箱）接口
 */
@RestController
@RequestMapping("/api/inbox")
public class InboxController {

    private final InboxService inboxService;

    public InboxController(InboxService inboxService) {
        this.inboxService = inboxService;
    }

    @GetMapping
    public Result<List<Responses.InboxItemVO>> list() {
        return Result.ok(inboxService.list());
    }

    @PostMapping
    public Result<Responses.InboxItemVO> create(@Valid @RequestBody Requests.InboxCreateRequest request) {
        return Result.ok(inboxService.create(request.title()));
    }

    @PutMapping("/{id}")
    public Result<Responses.InboxItemVO> rename(@PathVariable Long id,
                                                @Valid @RequestBody Requests.InboxRenameRequest request) {
        return Result.ok(inboxService.rename(id, request.title()));
    }

    @PostMapping("/{id}/delete")
    public Result<Void> remove(@PathVariable Long id) {
        inboxService.remove(id);
        return Result.ok();
    }

    @PostMapping("/{id}/convert")
    public Result<Responses.InboxConvertResp> convert(@PathVariable Long id,
                                                      @Valid @RequestBody Requests.InboxConvertRequest request) {
        return Result.ok(new Responses.InboxConvertResp(inboxService.convert(id, request.projectId())));
    }
}
