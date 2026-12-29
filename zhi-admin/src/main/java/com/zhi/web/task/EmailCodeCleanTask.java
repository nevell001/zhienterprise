package com.zhi.web.task;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import com.zhi.system.service.IEmailService;

/**
 * 邮箱验证码过期清理任务
 *
 * <p>每天凌晨清理数据库中已过期的邮箱验证码记录。</p>
 */
@Component("emailCodeCleanTask")
public class EmailCodeCleanTask
{
    private static final Logger log = LoggerFactory.getLogger(EmailCodeCleanTask.class);

    /** 邮件发送日志保留天数：失败通知正文可能含评论/留言内容等个人信息，不能无限期留存 */
    private static final int EMAIL_LOG_RETENTION_DAYS = 90;

    @Autowired
    private IEmailService emailService;

    @Autowired
    private ScheduledTaskMetrics taskMetrics;

    @Autowired
    private ScheduledTaskLock taskLock;

    /**
     * 每天凌晨 02:00 执行
     */
    @Scheduled(cron = "0 0 2 * * ?")
    public void cleanExpiredCodes()
    {
        // 跨实例互斥：@Scheduled 没有集群锁，多实例同周期会各跑一次
        // （浏览量重复累加、定时内容重复发布）。TTL 略小于调度周期且到期自动释放，
        // 抢不到锁的实例直接跳过本周期。
        if (!taskLock.acquire("emailCodeClean", 82800L))
        {
            return;
        }
        long start = taskMetrics.start();
        try
        {
            int count = emailService.cleanExpiredCodes();
            if (count > 0)
            {
                log.info("已清理过期邮箱验证码 {} 条", count);
            }
            int logs = emailService.cleanExpiredEmailLogs(EMAIL_LOG_RETENTION_DAYS);
            if (logs > 0)
            {
                log.info("已清理超过 {} 天的邮件发送日志 {} 条", EMAIL_LOG_RETENTION_DAYS, logs);
            }
            taskMetrics.record("email.codeClean", start, true);
        }
        catch (Exception e)
        {
            taskMetrics.record("email.codeClean", start, false);
            log.error("清理过期邮箱验证码失败", e);
        }
    }
}
