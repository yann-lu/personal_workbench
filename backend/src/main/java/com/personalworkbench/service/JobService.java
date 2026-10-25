package com.personalworkbench.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.personalworkbench.common.BizException;
import com.personalworkbench.dto.req.Requests;
import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.entity.JobApplication;
import com.personalworkbench.mapper.JobApplicationMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * 求职投递记录服务：投递记录增删改查，看板按 stage 分列与拖拽由前端完成。
 *
 * <p>日期口径统一 Asia/Shanghai（FieldValueCodec.ZONE）；applied_at 存 yyyy-MM-dd 字符串（可空）。
 */
@Service
@RequiredArgsConstructor
public class JobService {

    /** 允许的阶段取值（列表顺序即看板列顺序：投递中/笔试/一面/二面/三面/HR 面/Offer/已结束） */
    public static final List<String> STAGES =
            List.of("applied", "written", "first", "second", "third", "hr", "offer", "closed");

    /** 阶段缺省值 */
    private static final String DEFAULT_STAGE = "applied";

    private final JobApplicationMapper jobApplicationMapper;

    /**
     * 投递记录列表：按更新时间降序、id 降序（最近动的排前面），前端按 stage 分列
     */
    @Transactional(readOnly = true)
    public List<Responses.JobVO> list() {
        return jobApplicationMapper.selectList(new QueryWrapper<JobApplication>()
                        .orderByDesc("updated_at", "id"))
                .stream().map(this::toVO).toList();
    }

    /**
     * 新增投递记录：company trim 后非空；stage ∈ STAGES 缺省 applied；
     * appliedAt 缺省今天，提供时须为合法 yyyy-MM-dd
     */
    @Transactional
    public Responses.JobVO create(Requests.JobCreateRequest request) {
        JobApplication job = new JobApplication();
        job.setCompany(requireCompany(request.company()));
        job.setPosition(normalizeText(request.position()));
        job.setStage(normalizeStage(request.stage()));
        job.setAppliedAt(parseDateOr(request.appliedAt(), LocalDate.now(FieldValueCodec.ZONE)));
        job.setNote(normalizeText(request.note()));
        LocalDateTime now = LocalDateTime.now(FieldValueCodec.ZONE);
        job.setCreatedAt(now);
        job.setUpdatedAt(now);
        jobApplicationMapper.insert(job);
        return toVO(job);
    }

    /**
     * 全量更新投递记录（前端永远传全字段，可空字段透传清空；拖拽换阶段同样传全量卡片数据）
     */
    @Transactional
    public Responses.JobVO update(Long id, Requests.JobUpdateRequest request) {
        JobApplication job = mustGet(id);
        // updateById 会忽略 null 字段，这里用 UpdateWrapper 显式 set 保证可空字段可清空
        jobApplicationMapper.update(null, new UpdateWrapper<JobApplication>()
                .eq("id", id)
                .set("company", requireCompany(request.company()))
                .set("position", normalizeText(request.position()))
                .set("stage", normalizeStage(request.stage()))
                .set("applied_at", parseDateOr(request.appliedAt(), null))
                .set("note", normalizeText(request.note()))
                .set("updated_at", LocalDateTime.now(FieldValueCodec.ZONE)));
        // 重新查一次，返回库中最新状态
        return toVO(jobApplicationMapper.selectById(job.getId()));
    }

    /** 删除投递记录（@TableLogic 逻辑删） */
    @Transactional
    public void remove(Long id) {
        mustGet(id);
        jobApplicationMapper.deleteById(id);
    }

    // ---- 内部辅助 ----

    private Responses.JobVO toVO(JobApplication job) {
        return new Responses.JobVO(job.getId(), job.getCompany(), job.getPosition(),
                job.getStage(), job.getAppliedAt(), job.getNote(), job.getUpdatedAt());
    }

    private JobApplication mustGet(Long id) {
        JobApplication job = jobApplicationMapper.selectById(id);
        if (job == null) {
            throw BizException.notFound("投递记录不存在");
        }
        return job;
    }

    /** 公司名 trim 后非空，非法抛 badRequest */
    private String requireCompany(String company) {
        String trimmed = company == null ? "" : company.trim();
        if (trimmed.isEmpty()) {
            throw BizException.badRequest("公司名称不能为空");
        }
        return trimmed;
    }

    /** 阶段归一化：空白取缺省 applied；不在 STAGES 白名单内抛 badRequest */
    private String normalizeStage(String stage) {
        String normalized = stage == null || stage.isBlank() ? DEFAULT_STAGE : stage.trim();
        if (!STAGES.contains(normalized)) {
            throw BizException.badRequest("stage 仅支持 " + String.join("/", STAGES));
        }
        return normalized;
    }

    /**
     * 解析 yyyy-MM-dd 日期：空白返回缺省值（create 缺省今天；update 传 null=清空投递日期），非法抛 badRequest
     */
    private String parseDateOr(String text, LocalDate fallback) {
        if (text == null || text.isBlank()) {
            return fallback == null ? null : fallback.toString();
        }
        try {
            return LocalDate.parse(text.trim()).toString();
        } catch (DateTimeParseException ex) {
            throw BizException.badRequest("appliedAt 格式必须为 yyyy-MM-dd");
        }
    }

    /** 可空文本归一化：空白转 null，其余 trim 透传 */
    private String normalizeText(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        return text.trim();
    }
}
