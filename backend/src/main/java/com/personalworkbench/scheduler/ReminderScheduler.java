package com.personalworkbench.scheduler;

import com.personalworkbench.config.ReminderProps;
import com.personalworkbench.service.ReminderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 每日计划定时触发器：早上挑选任务并钉截止日期，晚上出聚焦与统计。
 * 异常只记日志不上抛，避免影响后续调度；enabled=false 时整体静默。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReminderScheduler {

    private final ReminderService reminderService;
    private final ReminderProps props;

    @Scheduled(cron = "${workbench.reminder.morning-cron:0 0 9 * * ?}", zone = "Asia/Shanghai")
    public void morning() {
        run("morning", reminderService::runMorning);
    }

    @Scheduled(cron = "${workbench.reminder.evening-cron:0 0 19 * * ?}", zone = "Asia/Shanghai")
    public void evening() {
        run("evening", reminderService::runEvening);
    }

    private void run(String name, Runnable job) {
        if (!props.isEnabled()) {
            return;
        }
        try {
            job.run();
            log.info("每日计划[{}]已生成", name);
        } catch (Exception ex) {
            log.error("每日计划[{}]生成失败", name, ex);
        }
    }
}
