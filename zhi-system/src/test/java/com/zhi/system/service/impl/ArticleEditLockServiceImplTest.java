package com.zhi.system.service.impl;

import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.zhi.common.core.redis.RedisCache;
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
 * 文章编辑草稿锁单测（Redis 软锁语义）
 */
@ExtendWith(MockitoExtension.class)
class ArticleEditLockServiceImplTest
{
    @Mock
    private RedisCache redisCache;

    @InjectMocks
    private ArticleEditLockServiceImpl lockService;

    private static final Long ID = 42L;
    private static final String KEY = "article:edit:lock:42";

    @Test
    void acquireWhenFree()
    {
        when(redisCache.getCacheObject(KEY)).thenReturn(null);

        ArticleEditLockResult result = lockService.acquire(ID, 1L, "甲");

        assertEquals("", result.getHolder());
        verify(redisCache).setCacheObject(eq(KEY), eq("1|甲"), eq(10), eq(TimeUnit.MINUTES));
    }

    @Test
    void reacquireBySameUserRefreshes()
    {
        when(redisCache.getCacheObject(KEY)).thenReturn("1|甲");

        ArticleEditLockResult result = lockService.acquire(ID, 1L, "甲");

        assertEquals("", result.getHolder(), "自己持锁应视为获取成功");
        verify(redisCache).setCacheObject(eq(KEY), eq("1|甲"), eq(10), eq(TimeUnit.MINUTES));
    }

    @Test
    void acquireConflictReportsHolder()
    {
        when(redisCache.getCacheObject(KEY)).thenReturn("2|乙");
        when(redisCache.getExpire(KEY)).thenReturn(300L);

        ArticleEditLockResult result = lockService.acquire(ID, 1L, "甲");

        assertEquals("乙", result.getHolder());
        assertEquals(300L, result.getRemainSeconds());
        verify(redisCache, never()).setCacheObject(any(), any(), any(), any());
    }

    @Test
    void releaseOnlyByHolder()
    {
        when(redisCache.getCacheObject(KEY)).thenReturn("2|乙");
        assertFalse(lockService.release(ID, 1L), "非持锁人不能释放他人锁");

        when(redisCache.getCacheObject(KEY)).thenReturn("1|甲");
        when(redisCache.deleteObject(KEY)).thenReturn(true);
        assertTrue(lockService.release(ID, 1L));
        verify(redisCache).deleteObject(KEY);
    }

    @Test
    void queryReportsHolderAndRemain()
    {
        when(redisCache.getCacheObject(KEY)).thenReturn("2|乙");
        when(redisCache.getExpire(KEY)).thenReturn(120L);

        ArticleEditLockResult result = lockService.query(ID);
        assertEquals("乙", result.getHolder());
        assertEquals(120L, result.getRemainSeconds());

        when(redisCache.getCacheObject(KEY)).thenReturn(null);
        assertEquals("", lockService.query(ID).getHolder());
    }
}
