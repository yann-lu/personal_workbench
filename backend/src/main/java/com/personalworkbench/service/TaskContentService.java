package com.personalworkbench.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.personalworkbench.common.BizException;
import com.personalworkbench.dto.req.Requests;
import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.entity.TaskContent;
import com.personalworkbench.mapper.TaskContentMapper;
import com.personalworkbench.mapper.TaskMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class TaskContentService {

    private final TaskContentMapper contentMapper;
    private final TaskMapper taskMapper;

    @Transactional(readOnly = true)
    public Responses.ContentVO get(Long taskId) {
        if (taskMapper.selectById(taskId) == null) {
            throw BizException.notFound("任务不存在");
        }
        TaskContent content = contentMapper.selectById(taskId);
        if (content == null) {
            return new Responses.ContentVO("", 0, null);
        }
        return new Responses.ContentVO(content.getMarkdown(), content.getVersion(), content.getUpdatedAt());
    }

    @Transactional
    public Responses.ContentVO save(Long taskId, Requests.ContentSaveRequest request) {
        if (taskMapper.selectById(taskId) == null) {
            throw BizException.notFound("任务不存在");
        }
        TaskContent existing = contentMapper.selectById(taskId);
        LocalDateTime now = LocalDateTime.now();

        if (existing == null) {
            if (request.expectedVersion() != 0) {
                throw BizException.conflict("版本不一致，请刷新后重试");
            }
            TaskContent content = new TaskContent();
            content.setTaskId(taskId);
            content.setMarkdown(request.markdown());
            content.setVersion(1);
            content.setUpdatedAt(now);
            contentMapper.insert(content);
            return new Responses.ContentVO(content.getMarkdown(), content.getVersion(), content.getUpdatedAt());
        }

        if (!existing.getVersion().equals(request.expectedVersion())) {
            throw BizException.conflict("内容已被他人修改，请刷新后重试");
        }
        existing.setMarkdown(request.markdown());
        existing.setVersion(existing.getVersion() + 1);
        existing.setUpdatedAt(now);
        contentMapper.updateById(existing);
        return new Responses.ContentVO(existing.getMarkdown(), existing.getVersion(), existing.getUpdatedAt());
    }
}
