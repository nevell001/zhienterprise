package com.zhi.web.task;

import java.util.Date;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import com.zhi.common.utils.ModernDateUtils;
import com.zhi.system.service.IDailyStatsService;
import com.zhi.system.service.IVisitLogService;

/**
 * 每日 PV/UV 统计任务
 *
 * <p>每小时把当日 Redis 计数汇总入 zhi_article_daily_stats（保证近实时）；
 * 每天 00:35 汇总前一日最终值并清理前一日 Redis 计数键。</p>
 */
@Component("dailyStatsSyncTask")
public class DailyStatsSyncTask
{
    private static final Logger log = LoggerFactory.getLogger(DailyStatsSyncTask.class);

    @Autowired
    private IDailyStatsService dailyStatsService;

    @Autowired
    private IVisitLogService visitLogService;

    @Autowired
    private ScheduledTaskMetrics taskMetrics;

    @Autowired
    private ScheduledTaskLock taskLock;

    /**
     * 每小时整点后 20 分：汇总当日
     */
    @Scheduled(cron = "0 20 * * * ?")
    public void syncToday()
    {
        // 跨实例互斥：@Scheduled 没有集群锁，多实例同周期会各跑一次
        // （浏览量重复累加、定时内容重复发布）。TTL 略小于调度周期且到期自动释放，
        // 抢不到锁的实例直接跳过本周期。
        if (!taskLock.acquire("statsSyncToday", 3000L))
        {
            return;
        }
        long start = taskMetrics.start();
        String today = ModernDateUtils.formatNow("yyyyMMdd");
        try
        {
            int handled = dailyStatsService.upsertDailyFromRedis(today);
            if (handled > 0)
            {
                log.info("每日 PV/UV 汇总完成（当日）：date={}, articles={}", today, handled);
            }
            taskMetrics.record("dailyStats.syncToday", start, true);
        }
        catch (Exception e)
        {
            taskMetrics.record("dailyStats.syncToday", start, false);
            log.error("汇总当日 PV/UV 失败: date={}", today, e);
        }
    }

    /**
     * 每天 00:35：汇总前一日并清理其 Redis 键
     */
    @Scheduled(cron = "0 35 0 * * ?")
    public void finalizeYesterday()
    {
        // 跨实例互斥：@Scheduled 没有集群锁，多实例同周期会各跑一次
        // （浏览量重复累加、定时内容重复发布）。TTL 略小于调度周期且到期自动释放，
        // 抢不到锁的实例直接跳过本周期。
        if (!taskLock.acquire("statsFinalizeYesterday", 82800L))
        {
            return;
        }
        long start = taskMetrics.start();
        Date yesterdayDate = ModernDateUtils.toDate(ModernDateUtils.getNowDateTime().minusDays(1));
        String yesterday = ModernDateUtils.format(yesterdayDate, "yyyyMMdd");
        try
        {
            int handled = dailyStatsService.upsertDailyFromRedis(yesterday);
            int cleaned = dailyStatsService.cleanupDailyRedisKeys(yesterday);
            if (handled > 0 || cleaned > 0)
            {
                log.info("前一日 PV/UV 定稿完成：date={}, articles={}, cleanedKeys={}", yesterday, handled, cleaned);
            }
            taskMetrics.record("dailyStats.finalizeYesterday", start, true);
        }
        catch (Exception e)
        {
            taskMetrics.record("dailyStats.finalizeYesterday", start, false);
            log.error("定稿前一日 PV/UV 失败: date={}", yesterday, e);
        }
    }

    /**
     * 每天 01:10：清理保留期之外的访问明细（默认保留 90 天）
     */
    @Scheduled(cron = "0 10 1 * * ?")
    public void cleanVisitLogs()
    {
        // 跨实例互斥：@Scheduled 没有集群锁，多实例同周期会各跑一次
        // （浏览量重复累加、定时内容重复发布）。TTL 略小于调度周期且到期自动释放，
        // 抢不到锁的实例直接跳过本周期。
        if (!taskLock.acquire("visitLogClean", 82800L))
        {
            return;
        }
        long start = taskMetrics.start();
        try
        {
            int cleaned = visitLogService.cleanVisitLogs(null);
            if (cleaned > 0)
            {
                log.info("访问明细清理完成：cleaned={}", cleaned);
            }
            taskMetrics.record("dailyStats.cleanVisitLogs", start, true);
        }
        catch (Exception e)
        {
            taskMetrics.record("dailyStats.cleanVisitLogs", start, false);
            log.error("清理访问明细失败", e);
        }
    }
}
