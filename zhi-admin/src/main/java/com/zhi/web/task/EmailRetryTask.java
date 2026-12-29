package com.zhi.web.task;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import com.zhi.system.service.IEmailService;

/**
 * 通知邮件失败重试任务
 *
 * <p>每 10 分钟扫描 zhi_email_log 中失败的通知类邮件（template=notify），
 * 重新投递并回写结果；验证码邮件有时效性，不参与重试。
 * 每条日志最多重试 {@code IEmailService#NOTIFY_MAX_RETRY} 次。</p>
 */
@Component("emailRetryTask")
public class EmailRetryTask
{
    private static final Logger log = LoggerFactory.getLogger(EmailRetryTask.class);

    @Autowired
    private IEmailService emailService;

    @Autowired
    private ScheduledTaskMetrics taskMetrics;

    @Autowired
    private ScheduledTaskLock taskLock;

    @Scheduled(cron = "0 */10 * * * ?")
    @Async("threadPoolTaskExecutor")
    public void retryFailedEmails()
    {
        // 跨实例互斥：@Scheduled 没有集群锁，多实例同周期会各跑一次
        // （浏览量重复累加、定时内容重复发布）。TTL 略小于调度周期且到期自动释放，
        // 抢不到锁的实例直接跳过本周期。
        if (!taskLock.acquire("emailRetry", 540L))
        {
            return;
        }
        long start = taskMetrics.start();
        try
        {
            int count = emailService.retryFailedNotifyMails();
            if (count > 0)
            {
                log.info("通知邮件重试完成：本次重试 {} 封", count);
            }
            taskMetrics.record("email.retry", start, true);
        }
        catch (Exception e)
        {
            taskMetrics.record("email.retry", start, false);
            log.error("通知邮件重试任务执行失败", e);
        }
    }
}
