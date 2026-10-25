package com.personalworkbench.controller;

import com.personalworkbench.common.Result;
import com.personalworkbench.dto.req.Requests;
import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.service.WheelService;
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
 * 任务转盘接口：转盘增删改查 + 参与任务全量替换 + 随机抽取留痕
 */
@RestController
@RequestMapping("/api/wheels")
public class WheelController {

    private final WheelService wheelService;

    public WheelController(WheelService wheelService) {
        this.wheelService = wheelService;
    }

    /** 转盘列表（含参与任务数与最近一次抽取结果），按创建时间升序 */
    @GetMapping
    public Result<List<Responses.WheelVO>> list() {
        return Result.ok(wheelService.list());
    }

    /** 创建转盘（name 非空） */
    @PostMapping
    public Result<Responses.WheelVO> create(@Valid @RequestBody Requests.WheelCreateRequest request) {
        return Result.ok(wheelService.create(request));
    }

    /** 转盘详情：参与任务 + 最近 50 条抽取记录 */
    @GetMapping("/{id}")
    public Result<Responses.WheelDetailVO> detail(@PathVariable Long id) {
        return Result.ok(wheelService.detail(id));
    }

    /** 重命名转盘 */
    @PutMapping("/{id}")
    public Result<Responses.WheelVO> rename(@PathVariable Long id,
                                            @Valid @RequestBody Requests.WheelRenameRequest request) {
        return Result.ok(wheelService.rename(id, request));
    }

    /** 删除转盘（逻辑删） */
    @PostMapping("/{id}/delete")
    public Result<Void> remove(@PathVariable Long id) {
        wheelService.remove(id);
        return Result.ok();
    }

    /** 全量替换参与任务（去重保序，空列表=清空），返回替换后的条目 */
    @PutMapping("/{id}/items")
    public Result<List<Responses.WheelItemVO>> replaceItems(@PathVariable Long id,
                                                            @RequestBody Requests.WheelItemsRequest request) {
        return Result.ok(wheelService.replaceItems(id, request));
    }

    /** 转一次：服务端随机选中并落一条抽取记录，返回本次结果 */
    @PostMapping("/{id}/spin")
    public Result<Responses.WheelSpinRecordVO> spin(@PathVariable Long id) {
        return Result.ok(wheelService.spin(id));
    }
}
