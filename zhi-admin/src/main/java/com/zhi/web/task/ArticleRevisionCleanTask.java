package com.zhi.web.task;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.zhi.system.service.IArticleService;

/**
 * 文章修订历史保留策略清理任务：每日清理超过数量/天数/总字节上限的旧快照。
 */
@Component("articleRevisionCleanTask")
public class ArticleRevisionCleanTask
{
    private static final Logger log = LoggerFactory.getLogger(ArticleRevisionCleanTask.class);

    @Autowired
    private IArticleService articleService;

    @Autowired
    private ScheduledTaskMetrics taskMetrics;

    @Autowired
    private ScheduledTaskLock taskLock;

    @Scheduled(cron = "0 30 3 * * ?")
    public void cleanRevisionHistories()
    {
        // 跨实例互斥：@Scheduled 没有集群锁，多实例同周期会各跑一次
        // （浏览量重复累加、定时内容重复发布）。TTL 略小于调度周期且到期自动释放，
        // 抢不到锁的实例直接跳过本周期。
        if (!taskLock.acquire("revisionClean", 82800L))
        {
            return;
        }
        long start = taskMetrics.start();
        try
        {
            int deleted = articleService.pruneAllRevisionHistories();
            if (deleted > 0)
            {
                log.info("文章修订历史清理完成：删除 {} 个旧版本", deleted);
            }
            taskMetrics.record("articleRevision.clean", start, true);
        }
        catch (Exception e)
        {
            taskMetrics.record("articleRevision.clean", start, false);
            log.error("文章修订历史清理任务执行失败", e);
        }
    }
}
