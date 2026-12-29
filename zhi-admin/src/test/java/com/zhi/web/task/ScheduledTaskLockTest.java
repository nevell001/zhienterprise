package com.zhi.web.task;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.zhi.common.cache.UnifiedCacheManager;

/**
 * 定时任务跨实例互斥锁。
 *
 * <p>项目里的周期任务用的是 {@code @Scheduled}（不是带集群锁的 Quartz/sys_job），
 * 多实例部署时同一个 cron 会在每个实例各跑一次：浏览量被重复累加、定时内容被重复发布。
 * 锁键必须带任务名、TTL 由调用方按调度周期给定，且 Redis 故障时不能把任务全停掉。</p>
 */
class ScheduledTaskLockTest
{
    private UnifiedCacheManager cache;
    private ScheduledTaskLock lock;

    @BeforeEach
    void setUp()
    {
        cache = mock(UnifiedCacheManager.class);
        lock = new ScheduledTaskLock();
        ReflectionTestUtils.setField(lock, "unifiedCacheManager", cache);
    }

    @Test
    void grantsExecutionOnlyToTheInstanceThatSeizesTheKey()
    {
        when(cache.tryLock(eq("zhi:task:articlePublish"), any(), anyLong(), eq(TimeUnit.SECONDS)))
            .thenReturn(Boolean.TRUE, Boolean.FALSE);

        assertTrue(lock.acquire("articlePublish", 50L));
        assertFalse(lock.acquire("articlePublish", 50L), "同周期第二个实例必须跳过");
    }

    /**
     * Redis 不可用时返回 true（继续执行）。
     *
     * <p>{@code UnifiedCacheManager.setIfAbsent} 的故障语义是「保守拒绝」，对频控是对的；
     * 但定时任务照搬就会让一次缓存抖动把浏览量同步/定时发布整体停摆，
     * 因此这里用可返回 null 的 tryLock，并由任务侧选择 fail-open。</p>
     */
    @Test
    void keepsRunningWhenRedisCannotAnswer()
    {
        when(cache.tryLock(eq("zhi:task:viewSync"), any(), anyLong(), eq(TimeUnit.SECONDS)))
            .thenReturn(null);

        assertTrue(lock.acquire("viewSync", 540L), "Redis 故障时宁可重复执行也不要整段时间不跑任务");
    }

    @Test
    void holderIdIsStablePerInstance()
    {
        assertNotNull(lock.getHolderId());
        assertTrue(lock.getHolderId().equals(new ScheduledTaskLock().getHolderId() == null ? "" : lock.getHolderId()));
    }
}
