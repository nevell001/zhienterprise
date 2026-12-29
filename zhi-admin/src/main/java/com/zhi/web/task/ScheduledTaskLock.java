package com.zhi.web.task;

import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.zhi.common.cache.UnifiedCacheManager;

/**
 * 定时任务的跨实例互斥锁。
 *
 * <p>项目里的周期任务用的是 Spring {@code @Scheduled}（{@code RuoYiApplication} 上
 * {@code @EnableScheduling}），而不是 {@code sys_job}/Quartz。Quartz 走数据库 JobStore 自带集群锁，
 * {@code @Scheduled} 没有 —— 一旦横向扩容（或多个 Pod 同时起），同一个 cron 会在每个实例各跑一次：
 * 浏览量增量被重复累加、定时文章被重复发布、统计聚合被重复执行。后台「定时任务」页面既看不到
 * 这些任务，也停不掉它们。</p>
 *
 * <p>用法：每个任务在方法开头 {@code if (!lock.acquire("任务名", TTL秒)) return;}。
 * <b>刻意不主动释放</b>：TTL 取略小于调度周期，同周期的其它实例抢不到就跳过，
 * 下一周期锁已自然到期。若改为「执行完就删」，先跑完的实例会把锁删掉，
 * 同周期里后触发的实例又会重跑一遍，等于没加锁。</p>
 */
@Component
public class ScheduledTaskLock
{
    private static final Logger log = LoggerFactory.getLogger(ScheduledTaskLock.class);

    /** 锁键前缀，与其它运行时键（浏览量缓冲、限流、冷却）共用 {@code zhi:} 命名空间 */
    private static final String KEY_PREFIX = "zhi:task:";

    @Autowired
    private UnifiedCacheManager unifiedCacheManager;

    /** 进程内一次性生成的持有者标识，仅用于日志与排障归属 */
    private final String holderId = java.util.UUID.randomUUID().toString();

    /**
     * 尝试占用本次调度周期。
     *
     * @param task 任务名（稳定、唯一，如 {@code articlePublish}）
     * @param ttlSeconds 占用时长，应略小于该任务的调度周期
     * @return true 表示由本实例执行；false 表示已有实例在执行，本次应直接返回
     */
    public boolean acquire(String task, long ttlSeconds)
    {
        Boolean acquired = unifiedCacheManager.tryLock(KEY_PREFIX + task, holderId, ttlSeconds, TimeUnit.SECONDS);
        if (acquired == null)
        {
            // Redis 不可用时继续执行：单实例是常态，因为缓存抖动而整天不同步浏览量、
            // 不发定时文章，代价远大于小概率的重复执行
            log.warn("定时任务锁不可用（Redis 异常），本次按单实例继续执行: task={}", task);
            return true;
        }
        if (!acquired)
        {
            log.debug("定时任务已由其它实例占用本周期，跳过: task={}", task);
        }
        return acquired;
    }

    /** 仅供测试与排障：当前进程标识 */
    public String getHolderId()
    {
        return holderId;
    }
}
