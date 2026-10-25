package com.personalworkbench.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.ArrayList;
import java.util.List;

/**
 * 每日计划（定时提醒）规则配置。
 *
 * <p>挑选规则全部收敛在配置里，调整规则改 application.yml 即可，不用动代码：
 * 工作日 = 主线 1 条 + 当日轮换各 1 条；周末 = 主线 2 条 + 轮换池各项目 1 条。
 */
@Data
@Validated
@ConfigurationProperties(prefix = "workbench.reminder")
public class ReminderProps {

    /** 总开关：关闭后定时任务不执行，「今日计划」也不再懒生成 */
    private boolean enabled = true;

    /** 早上计划触发 cron（6 位：秒 分 时 日 月 周），Asia/Shanghai */
    private String morningCron = "0 0 9 * * ?";

    /** 晚上计划触发 cron（今晚聚焦 + 今日完成统计） */
    private String eveningCron = "0 0 19 * * ?";

    /** 主线学习项目：总是优先挑选，进行中任务优先 */
    private String mainlineProject = "小傅哥";

    /** 不参与自动挑选的项目（工作区，条数不固定，由用户自己在工作台维护） */
    private List<String> excludedProjects = List.of("工作", "项目梳理");

    /** 全库进行中任务数超过该值时，早计划附带降级提醒 */
    private int wipLimit = 3;

    /** 每日轮换：days=周一(1)..周日(7)，projects=当天各挑 1 条的项目 */
    private List<RotationRule> rotation = new ArrayList<>();

    @Data
    public static class RotationRule {
        /** 生效的星期几，1=周一 .. 7=周日 */
        private List<Integer> days = new ArrayList<>();
        /** 当天轮换的项目名，按顺序各挑 1 条 */
        private List<String> projects = new ArrayList<>();
    }
}
