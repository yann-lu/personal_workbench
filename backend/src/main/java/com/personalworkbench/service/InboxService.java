package com.personalworkbench.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.personalworkbench.common.BizException;
import com.personalworkbench.dto.req.Requests;
import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.entity.InboxTask;
import com.personalworkbench.entity.Project;
import com.personalworkbench.mapper.InboxTaskMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 收件箱（捕获箱）服务：捕获物的增删改查与转任务
 */
@Service
@RequiredArgsConstructor
public class InboxService {

    private final InboxTaskMapper inboxTaskMapper;
    private final ProjectService projectService;
    private final TaskService taskService;

    /**
     * 未处理捕获物列表（done=0，逻辑未删由 @TableLogic 保证），按创建时间倒序
     */
    @Transactional(readOnly = true)
    public List<Responses.InboxItemVO> list() {
        return inboxTaskMapper.selectList(new QueryWrapper<InboxTask>()
                        .eq("done", 0)
                        .isNull("scheduled_date")
                        .isNull("completed_at")
                        .orderByDesc("created_at", "id"))
                .stream()
                .map(Responses.InboxItemVO::of)
                .toList();
    }

    /**
     * 新建捕获物，title trim 后非空
     */
    @Transactional
    public Responses.InboxItemVO create(String title) {
        InboxTask item = new InboxTask();
        item.setTitle(mustTitle(title));
        item.setDone(0);
        item.setCreatedAt(LocalDateTime.now());
        item.setUpdatedAt(LocalDateTime.now());
        inboxTaskMapper.insert(item);
        return Responses.InboxItemVO.of(item);
    }

    /**
     * 重命名捕获物
     */
    @Transactional
    public Responses.InboxItemVO rename(Long id, String title) {
        InboxTask item = mustGet(id);
        item.setTitle(mustTitle(title));
        item.setUpdatedAt(LocalDateTime.now());
        inboxTaskMapper.updateById(item);
        return Responses.InboxItemVO.of(item);
    }

    /**
     * 删除捕获物（@TableLogic 逻辑删）
     */
    @Transactional
    public void remove(Long id) {
        mustGet(id);
        inboxTaskMapper.deleteById(id);
    }

    /**
     * 捕获物转为项目下任务：复用 TaskService.createTask 保证 title→任务与内置字段初始化一致；
     * 成功后捕获物置为已处理并回填转换结果，返回新任务 ID；
     * 已处理（done=1）的捕获物不可重复转换
     */
    @Transactional
    public Long convert(Long id, Long projectId) {
        InboxTask item = mustGet(id);
        if (item.getDone() != null && item.getDone() == 1) {
            throw BizException.badRequest("该条目已处理");
        }
        Project project = projectService.getById(projectId);
        if (project.getArchived() != null && project.getArchived() == 1) {
            throw BizException.badRequest("项目已归档，无法转入任务");
        }
        Responses.TaskRowVO row = taskService.createTask(projectId,
                new Requests.TaskCreateRequest(item.getTitle(), null, null));
        item.setDone(1);
        item.setConvertedProjectId(projectId);
        item.setConvertedTaskId(row.getId());
        item.setUpdatedAt(LocalDateTime.now());
        inboxTaskMapper.updateById(item);
        return row.getId();
    }

    private InboxTask mustGet(Long id) {
        InboxTask item = inboxTaskMapper.selectById(id);
        if (item == null) {
            throw BizException.notFound("捕获物不存在");
        }
        return item;
    }

    private String mustTitle(String title) {
        if (title == null || title.trim().isEmpty()) {
            throw BizException.badRequest("标题不能为空");
        }
        return title.trim();
    }
}
