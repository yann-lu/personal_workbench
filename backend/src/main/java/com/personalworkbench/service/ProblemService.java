package com.personalworkbench.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.personalworkbench.common.BizException;
import com.personalworkbench.dto.req.Requests;
import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.entity.Problem;
import com.personalworkbench.mapper.ProblemMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Set;

/**
 * 刷题记录服务：题目增删改查 + 统计 + 重刷队列复盘顺延。
 *
 * <p>日期口径统一 Asia/Shanghai（FieldValueCodec.ZONE）；solved_at/next_review_at 存 yyyy-MM-dd 字符串，
 * 该格式字典序与时间序一致，可直接用于 SQL 比较。复盘间隔为固定序列 [1,3,7,14,30]：
 * 第 1 次复盘后 next = 今天 + 1 天，第 2 次 +3 天……第 5 次及以后固定 +30 天。
 */
@Service
@RequiredArgsConstructor
public class ProblemService {

    /** 允许的难度取值 */
    private static final Set<String> ALLOWED_DIFFICULTIES = Set.of("easy", "medium", "hard");

    /** 复盘间隔序列（天）：第 n 次复盘后 next = 今天 + seq[min(n, 5)-1]，第 5 次及以后固定 +30 */
    private static final int[] REVIEW_INTERVALS = {1, 3, 7, 14, 30};

    private final ProblemMapper problemMapper;

    /**
     * 题目列表。
     *
     * @param scope review=待重刷队列（next_review_at 非空且 ≤ 今天，按 next_review_at 升序）；
     *              all（缺省）=全部题目（按刷题日期降序、id 降序）
     */
    @Transactional(readOnly = true)
    public List<Responses.ProblemVO> list(String scope) {
        String s = scope == null || scope.isBlank() ? "all" : scope.trim();
        QueryWrapper<Problem> wrapper = new QueryWrapper<>();
        switch (s) {
            case "review" -> wrapper.isNotNull("next_review_at")
                    .le("next_review_at", LocalDate.now(FieldValueCodec.ZONE).toString())
                    .orderByAsc("next_review_at", "id");
            case "all" -> wrapper.orderByDesc("solved_at", "id");
            default -> throw BizException.badRequest("scope 仅支持 all/review");
        }
        return problemMapper.selectList(wrapper).stream().map(this::toVO).toList();
    }

    /**
     * 统计行：累计题数、本周新刷（solved_at 在本周一..今天，Asia/Shanghai 周一锚点）、待重刷数（重刷队列同口径）
     */
    @Transactional(readOnly = true)
    public Responses.ProblemStatsVO stats() {
        LocalDate today = LocalDate.now(FieldValueCodec.ZONE);
        LocalDate monday = today.with(DayOfWeek.MONDAY);
        Long total = problemMapper.selectCount(null);
        Long weekCount = problemMapper.selectCount(new QueryWrapper<Problem>()
                .ge("solved_at", monday.toString())
                .le("solved_at", today.toString()));
        Long dueCount = problemMapper.selectCount(new QueryWrapper<Problem>()
                .isNotNull("next_review_at")
                .le("next_review_at", today.toString()));
        return new Responses.ProblemStatsVO(total, weekCount, dueCount);
    }

    /**
     * 录入题目：title trim 后非空；difficulty ∈ easy/medium/hard 或空；
     * solvedAt 缺省今天；nextReviewAt 可空=不进重刷队列，提供时须为合法 yyyy-MM-dd
     */
    @Transactional
    public Responses.ProblemVO create(Requests.ProblemCreateRequest request) {
        Problem problem = new Problem();
        problem.setTitle(trimTitle(request.title()));
        problem.setPlatform(normalizeText(request.platform()));
        problem.setUrl(normalizeText(request.url()));
        problem.setDifficulty(normalizeDifficulty(request.difficulty()));
        problem.setTags(normalizeText(request.tags()));
        problem.setNote(normalizeText(request.note()));
        problem.setSolvedAt(parseDateOr(request.solvedAt(), "solvedAt",
                LocalDate.now(FieldValueCodec.ZONE)).toString());
        problem.setNextReviewAt(parseOptionalDate(request.nextReviewAt(), "nextReviewAt"));
        problem.setReviewCount(0);
        LocalDateTime now = LocalDateTime.now(FieldValueCodec.ZONE);
        problem.setCreatedAt(now);
        problem.setUpdatedAt(now);
        problemMapper.insert(problem);
        return toVO(problem);
    }

    /**
     * 全量更新题目（前端表单永远传全字段，可空字段透传清空；solvedAt 必填）
     */
    @Transactional
    public Responses.ProblemVO update(Long id, Requests.ProblemUpdateRequest request) {
        Problem problem = mustGet(id);
        // updateById 会忽略 null 字段，这里用 UpdateWrapper 显式 set 保证可空字段可清空
        problemMapper.update(null, new UpdateWrapper<Problem>()
                .eq("id", id)
                .set("title", trimTitle(request.title()))
                .set("platform", normalizeText(request.platform()))
                .set("url", normalizeText(request.url()))
                .set("difficulty", normalizeDifficulty(request.difficulty()))
                .set("tags", normalizeText(request.tags()))
                .set("note", normalizeText(request.note()))
                .set("solved_at", requireDate(request.solvedAt(), "solvedAt"))
                .set("next_review_at", parseOptionalDate(request.nextReviewAt(), "nextReviewAt"))
                .set("updated_at", LocalDateTime.now(FieldValueCodec.ZONE)));
        // 重新查一次，返回库中最新状态（review_count 不随全量更新变化）
        return toVO(problemMapper.selectById(problem.getId()));
    }

    /** 删除题目（@TableLogic 逻辑删） */
    @Transactional
    public void remove(Long id) {
        mustGet(id);
        problemMapper.deleteById(id);
    }

    /**
     * 复盘一次：review_count+1，next_review_at = 今天 + 固定间隔序列
     * （第 1 次 +1 天、第 2 次 +3 天、第 3 次 +7 天、第 4 次 +14 天、第 5 次及以后 +30 天）
     */
    @Transactional
    public Responses.ProblemReviewResp review(Long id) {
        Problem problem = mustGet(id);
        int newCount = (problem.getReviewCount() == null ? 0 : problem.getReviewCount()) + 1;
        int days = REVIEW_INTERVALS[Math.min(newCount, REVIEW_INTERVALS.length) - 1];
        LocalDate next = LocalDate.now(FieldValueCodec.ZONE).plusDays(days);
        problemMapper.update(null, new UpdateWrapper<Problem>()
                .eq("id", id)
                .set("review_count", newCount)
                .set("next_review_at", next.toString())
                .set("updated_at", LocalDateTime.now(FieldValueCodec.ZONE)));
        return new Responses.ProblemReviewResp(next.toString());
    }

    // ---- 内部辅助 ----

    private Responses.ProblemVO toVO(Problem problem) {
        return new Responses.ProblemVO(problem.getId(), problem.getTitle(), problem.getPlatform(),
                problem.getUrl(), problem.getDifficulty(), problem.getTags(), problem.getNote(),
                problem.getSolvedAt(), problem.getReviewCount(), problem.getNextReviewAt());
    }

    private Problem mustGet(Long id) {
        Problem problem = problemMapper.selectById(id);
        if (problem == null) {
            throw BizException.notFound("题目不存在");
        }
        return problem;
    }

    /** 标题 trim 后非空，非法抛 badRequest */
    private String trimTitle(String title) {
        String trimmed = title == null ? "" : title.trim();
        if (trimmed.isEmpty()) {
            throw BizException.badRequest("标题不能为空");
        }
        return trimmed;
    }

    /** 可空文本归一化：空白转 null，其余 trim 透传 */
    private String normalizeText(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        return text.trim();
    }

    /** 难度归一化：空白转 null；非空时须 ∈ easy/medium/hard */
    private String normalizeDifficulty(String difficulty) {
        String normalized = normalizeText(difficulty);
        if (normalized != null && !ALLOWED_DIFFICULTIES.contains(normalized)) {
            throw BizException.badRequest("difficulty 仅支持 easy/medium/hard");
        }
        return normalized;
    }

    /**
     * 解析 yyyy-MM-dd 日期：空白返回缺省值（create 用于 solvedAt 缺省今天），非法抛 badRequest
     */
    private LocalDate parseDateOr(String text, String paramName, LocalDate fallback) {
        if (text == null || text.isBlank()) {
            return fallback;
        }
        try {
            return LocalDate.parse(text.trim());
        } catch (DateTimeParseException ex) {
            throw BizException.badRequest(paramName + " 格式必须为 yyyy-MM-dd");
        }
    }

    /** 必填日期解析（update 的全量更新语义），空白或非法抛 badRequest */
    private String requireDate(String text, String paramName) {
        if (text == null || text.isBlank()) {
            throw BizException.badRequest(paramName + " 不能为空");
        }
        return parseDateOr(text, paramName, null).toString();
    }

    /** 可空日期解析：空白返回 null（=不进重刷队列），非法抛 badRequest */
    private String parseOptionalDate(String text, String paramName) {
        return (text == null || text.isBlank()) ? null : parseDateOr(text, paramName, null).toString();
    }
}
