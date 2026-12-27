package com.zhi.system.service.impl;

import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.zhi.common.cache.UnifiedCacheManager;
import com.zhi.system.service.IArticleEditLockService.ArticleEditLockResult;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 文章编辑草稿锁单测（Redis 软锁语义）：获取必须原子，续期/释放必须校验持锁人。
 */
@ExtendWith(MockitoExtension.class)
class ArticleEditLockServiceImplTest
{
    @Mock
    private UnifiedCacheManager cacheManager;

    @InjectMocks
    private ArticleEditLockServiceImpl lockService;

    private static final Long ID = 42L;
    private static final String KEY = "article:edit:lock:42";

    @Test
    void acquireWhenFreeUsesAtomicSetNx()
    {
        when(cacheManager.setIfAbsent(eq(KEY), eq("1|甲"), eq(10L), eq(TimeUnit.MINUTES))).thenReturn(true);

        ArticleEditLockResult result = lockService.acquire(ID, 1L, "甲");

        assertEquals("", result.getHolder());
        verify(cacheManager).setIfAbsent(eq(KEY), eq("1|甲"), eq(10L), eq(TimeUnit.MINUTES));
        verify(cacheManager, never()).get(KEY, String.class);
    }

    @Test
    void concurrentAcquireSecondUserSeesFirstAsHolder()
    {
        when(cacheManager.setIfAbsent(eq(KEY), eq("2|乙"), eq(10L), eq(TimeUnit.MINUTES))).thenReturn(false);
        when(cacheManager.get(KEY, String.class)).thenReturn("1|甲");
        when(cacheManager.getExpire(KEY)).thenReturn(240L);

        ArticleEditLockResult result = lockService.acquire(ID, 2L, "乙");

        assertEquals("甲", result.getHolder(), "竞争失败的一方必须看到先持锁的人，不能也返回成功");
        assertEquals(240L, result.getRemainSeconds());
    }

    @Test
    void reacquireBySameUserRefreshesWithCas()
    {
        when(cacheManager.setIfAbsent(eq(KEY), eq("1|甲"), eq(10L), eq(TimeUnit.MINUTES))).thenReturn(false);
        when(cacheManager.get(KEY, String.class)).thenReturn("1|甲");
        when(cacheManager.compareAndExpire(eq(KEY), eq("1|甲"), eq(10L), eq(TimeUnit.MINUTES))).thenReturn(true);

        ArticleEditLockResult result = lockService.acquire(ID, 1L, "甲");

        assertEquals("", result.getHolder(), "自己持锁应视为获取成功");
        verify(cacheManager).compareAndExpire(eq(KEY), eq("1|甲"), eq(10L), eq(TimeUnit.MINUTES));
    }

    @Test
    void acquireConflictReportsHolder()
    {
        when(cacheManager.setIfAbsent(any(), any(), anyLong(), any())).thenReturn(false);
        when(cacheManager.get(KEY, String.class)).thenReturn("2|乙");
        when(cacheManager.getExpire(KEY)).thenReturn(300L);

        ArticleEditLockResult result = lockService.acquire(ID, 1L, "甲");

        assertEquals("乙", result.getHolder());
        assertEquals(300L, result.getRemainSeconds());
        verify(cacheManager, never()).compareAndExpire(any(), any(), anyLong(), any());
    }

    @Test
    void releaseOnlyByHolderUsesCasDelete()
    {
        when(cacheManager.get(KEY, String.class)).thenReturn("2|乙");
        assertFalse(lockService.release(ID, 1L), "非持锁人不能释放他人锁");

        when(cacheManager.get(KEY, String.class)).thenReturn("1|甲");
        when(cacheManager.compareAndDelete(KEY, "1|甲")).thenReturn(true);
        assertTrue(lockService.release(ID, 1L));
        verify(cacheManager).compareAndDelete(KEY, "1|甲");
    }

    @Test
    void queryReportsHolderAndRemain()
    {
        when(cacheManager.get(KEY, String.class)).thenReturn("2|乙");
        when(cacheManager.getExpire(KEY)).thenReturn(120L);

        ArticleEditLockResult result = lockService.query(ID);
        assertEquals("乙", result.getHolder());
        assertEquals(120L, result.getRemainSeconds());

        when(cacheManager.get(KEY, String.class)).thenReturn(null);
        assertEquals("", lockService.query(ID).getHolder());
    }
}
