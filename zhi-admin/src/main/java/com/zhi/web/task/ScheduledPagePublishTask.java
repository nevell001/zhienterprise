package com.zhi.web.task;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import com.zhi.system.service.IPageService;

/**
 * 页面定时发布任务
 *
 * <p>每分钟扫描一次，将已到发布时间的定时页面（status=2）自动置为已发布（status=1）。</p>
 */
@Component("scheduledPagePublishTask")
public class ScheduledPagePublishTask
{
    private static final Logger log = LoggerFactory.getLogger(ScheduledPagePublishTask.class);

    @Autowired
    private IPageService pageService;

    @Autowired
    private ScheduledTaskMetrics taskMetrics;

    @Autowired
    private ScheduledTaskLock taskLock;

    @Scheduled(cron = "0 * * * * ?")
    public void publishDuePages()
    {
        // 跨实例互斥：@Scheduled 没有集群锁，多实例同周期会各跑一次
        // （浏览量重复累加、定时内容重复发布）。TTL 略小于调度周期且到期自动释放，
        // 抢不到锁的实例直接跳过本周期。
        if (!taskLock.acquire("pagePublish", 50L))
        {
            return;
        }
        long start = taskMetrics.start();
        try
        {
            int published = pageService.publishScheduledPages();
            if (published > 0)
            {
                log.info("页面定时发布完成：共发布 {} 个页面", published);
            }
            taskMetrics.record("pagePublish", start, true);
        }
        catch (Exception e)
        {
            taskMetrics.record("pagePublish", start, false);
            log.error("页面定时发布任务执行失败", e);
        }
    }
}
