package com.personalworkbench.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.personalworkbench.common.BizException;
import com.personalworkbench.dto.req.Requests;
import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.entity.Task;
import com.personalworkbench.entity.Wheel;
import com.personalworkbench.entity.WheelItem;
import com.personalworkbench.entity.WheelSpinRecord;
import com.personalworkbench.mapper.TaskMapper;
import com.personalworkbench.mapper.WheelItemMapper;
import com.personalworkbench.mapper.WheelMapper;
import com.personalworkbench.mapper.WheelSpinRecordMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 任务转盘服务：转盘增删改查 + 参与任务全量替换 + 随机抽取并留痕。
 *
 * <p>条目只存 task_id，展示时联查任务取当前标题；任务被删除后对应条目自然失效
 * （resolveLiveItems 过滤，不做物理清理）。抽取在服务端完成（随机数 + 记录落库同事务），
 * 前端转盘动画只是把服务端给定的结果演示出来，保证记录与结果一致。
 */
@Service
@RequiredArgsConstructor
public class WheelService {

    /** 单个转盘参与任务上限（再大扇区文字已不可读） */
    private static final int MAX_ITEMS = 24;

    /** 详情/列表返回的抽取记录条数 */
    private static final int RECORD_LIMIT = 50;

    private final WheelMapper wheelMapper;
    private final WheelItemMapper wheelItemMapper;
    private final WheelSpinRecordMapper wheelSpinRecordMapper;
    private final TaskMapper taskMapper;
    private final ObjectMapper objectMapper;

    /**
     * 转盘列表：按创建时间升序，附参与任务数与最近一次抽取结果（复用入口一眼见上次抽到谁）
     */
    @Transactional(readOnly = true)
    public List<Responses.WheelVO> list() {
        List<Wheel> wheels = wheelMapper.selectList(new QueryWrapper<Wheel>()
                .orderByAsc("created_at", "id"));
        return wheels.stream().map(wheel -> {
            Long count = wheelItemMapper.selectCount(new QueryWrapper<WheelItem>()
                    .eq("wheel_id", wheel.getId()));
            WheelSpinRecord last = wheelSpinRecordMapper.selectOne(new QueryWrapper<WheelSpinRecord>()
                    .eq("wheel_id", wheel.getId())
                    .orderByDesc("id")
                    .last("LIMIT 1"));
            return new Responses.WheelVO(wheel.getId(), wheel.getName(), count.intValue(),
                    last == null ? null : last.getCreatedAt(),
                    last == null ? null : last.getTaskTitle());
        }).toList();
    }

    /**
     * 创建转盘：name trim 后非空
     */
    @Transactional
    public Responses.WheelVO create(Requests.WheelCreateRequest request) {
        String name = validName(request.name());
        LocalDateTime now = LocalDateTime.now(FieldValueCodec.ZONE);
        Wheel wheel = new Wheel();
        wheel.setName(name);
        wheel.setCreatedAt(now);
        wheel.setUpdatedAt(now);
        wheelMapper.insert(wheel);
        return new Responses.WheelVO(wheel.getId(), name, 0, null, null);
    }

    /**
     * 重命名转盘
     */
    @Transactional
    public Responses.WheelVO rename(Long id, Requests.WheelRenameRequest request) {
        Wheel wheel = mustGet(id);
        wheel.setName(validName(request.name()));
        wheel.setUpdatedAt(LocalDateTime.now(FieldValueCodec.ZONE));
        wheelMapper.updateById(wheel);
        Long count = wheelItemMapper.selectCount(new QueryWrapper<WheelItem>().eq("wheel_id", id));
        return new Responses.WheelVO(wheel.getId(), wheel.getName(), count.intValue(), null, null);
    }

    /**
     * 删除转盘（逻辑删）；条目与抽取记录留存无碍，不随删
     */
    @Transactional
    public void remove(Long id) {
        mustGet(id);
        wheelMapper.deleteById(id);
    }

    /**
     * 转盘详情：参与任务（当前标题）+ 最近 50 条抽取记录（时间倒序）
     */
    @Transactional(readOnly = true)
    public Responses.WheelDetailVO detail(Long id) {
        Wheel wheel = mustGet(id);
        List<Responses.WheelSpinRecordVO> records = wheelSpinRecordMapper.selectList(
                        new QueryWrapper<WheelSpinRecord>()
                                .eq("wheel_id", id)
                                .orderByDesc("id")
                                .last("LIMIT " + RECORD_LIMIT))
                .stream().map(this::toRecordVO).toList();
        return new Responses.WheelDetailVO(id, wheel.getName(), resolveLiveItems(id), records);
    }

    /**
     * 全量替换参与任务：taskIds 去重保序，空列表=清空；校验任务全部存在（含未删除）。
     * 已删除任务的旧条目在替换时被一并冲掉。
     */
    @Transactional
    public List<Responses.WheelItemVO> replaceItems(Long id, Requests.WheelItemsRequest request) {
        mustGet(id);
        LinkedHashSet<Long> taskIds = new LinkedHashSet<>(
                request.taskIds() == null ? List.of() : request.taskIds());
        if (taskIds.size() > MAX_ITEMS) {
            throw BizException.badRequest("转盘最多支持 " + MAX_ITEMS + " 个参与任务");
        }
        if (!taskIds.isEmpty()) {
            List<Task> live = taskMapper.selectBatchIds(taskIds);
            if (live.size() != taskIds.size()) {
                throw BizException.badRequest("部分任务不存在或已删除");
            }
        }
        wheelItemMapper.delete(new QueryWrapper<WheelItem>().eq("wheel_id", id));
        LocalDateTime now = LocalDateTime.now(FieldValueCodec.ZONE);
        int sort = 0;
        for (Long taskId : taskIds) {
            WheelItem item = new WheelItem();
            item.setWheelId(id);
            item.setTaskId(taskId);
            item.setSort(sort++);
            item.setCreatedAt(now);
            wheelItemMapper.insert(item);
        }
        Wheel wheel = mustGet(id);
        wheel.setUpdatedAt(now);
        wheelMapper.updateById(wheel);
        return resolveLiveItems(id);
    }

    /**
     * 转一次：服务端随机选中一个参与任务，落一条抽取记录（含标题与参与列表快照），返回本次结果。
     * 前端拿到结果后把转盘动画转到对应扇区，动画本身不产生随机性。
     */
    @Transactional
    public Responses.WheelSpinRecordVO spin(Long id) {
        mustGet(id);
        List<Responses.WheelItemVO> items = resolveLiveItems(id);
        if (items.isEmpty()) {
            throw BizException.badRequest("转盘中还没有参与任务，先添加几个");
        }
        Responses.WheelItemVO chosen = items.get(ThreadLocalRandom.current().nextInt(items.size()));
        List<String> titles = items.stream().map(Responses.WheelItemVO::title).toList();
        WheelSpinRecord record = new WheelSpinRecord();
        record.setWheelId(id);
        record.setTaskId(chosen.taskId());
        record.setTaskTitle(chosen.title());
        record.setItemCount(items.size());
        record.setItemsJson(writeSnapshot(titles));
        record.setCreatedAt(LocalDateTime.now(FieldValueCodec.ZONE));
        wheelSpinRecordMapper.insert(record);
        return toRecordVO(record);
    }

    // ---- 内部辅助 ----

    /**
     * 条目 → 带当前任务标题的 VO：join 任务表取标题，任务已删除（逻辑删）的条目被过滤掉
     */
    private List<Responses.WheelItemVO> resolveLiveItems(Long wheelId) {
        List<WheelItem> items = wheelItemMapper.selectList(new QueryWrapper<WheelItem>()
                .eq("wheel_id", wheelId)
                .orderByAsc("sort", "id"));
        if (items.isEmpty()) {
            return List.of();
        }
        List<Long> taskIds = items.stream().map(WheelItem::getTaskId).distinct().toList();
        Map<Long, Task> tasks = taskMapper.selectBatchIds(taskIds).stream()
                .collect(Collectors.toMap(Task::getId, Function.identity()));
        return items.stream()
                .filter(item -> tasks.containsKey(item.getTaskId()))
                .map(item -> new Responses.WheelItemVO(item.getId(), item.getTaskId(),
                        tasks.get(item.getTaskId()).getTitle()))
                .toList();
    }

    private Responses.WheelSpinRecordVO toRecordVO(WheelSpinRecord record) {
        return new Responses.WheelSpinRecordVO(record.getId(), record.getWheelId(),
                record.getTaskId(), record.getTaskTitle(), record.getItemCount(),
                parseSnapshot(record.getItemsJson()), record.getCreatedAt());
    }

    private String writeSnapshot(List<String> titles) {
        try {
            return objectMapper.writeValueAsString(titles);
        } catch (JsonProcessingException e) {
            return null;
        }
    }

    private List<String> parseSnapshot(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() {
            });
        } catch (JsonProcessingException e) {
            return List.of();
        }
    }

    private String validName(String raw) {
        String name = raw == null ? "" : raw.trim();
        if (name.isEmpty()) {
            throw BizException.badRequest("名称不能为空");
        }
        return name;
    }

    private Wheel mustGet(Long id) {
        Wheel wheel = wheelMapper.selectById(id);
        if (wheel == null) {
            throw BizException.notFound("转盘不存在");
        }
        return wheel;
    }
}
