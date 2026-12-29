package com.zhi.common.cache.aspect;

import com.zhi.common.cache.SiteCacheManager;
import com.zhi.common.cache.annotation.SiteCacheable;
import com.zhi.common.cache.annotation.SiteCacheEvict;
import com.zhi.common.constant.CacheConstants;
import org.aspectj.lang.ProceedingJoinPoint;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

/**
 * 缓存切面单元测试
 * 
 * <p>重点覆盖 @SiteCacheEvict：博客设置写入后必须清除公开设置聚合缓存，
 * 否则前台最多 1 小时拿不到新值（曾导致后台开关“不生效”）。</p>
 *
 * @author test
 * @date 2026-09-10
 */
@ExtendWith(MockitoExtension.class)
class CacheAspectTest {

    @Mock
    private SiteCacheManager siteCacheManager;

    @Mock
    private ProceedingJoinPoint joinPoint;

    @InjectMocks
    private CacheAspect cacheAspect;

    @BeforeEach
    void setUp() throws Throwable {
        lenient().when(joinPoint.proceed()).thenReturn("ok");
    }

    /**
     * 长参数哈希碰撞不得共用缓存键。
     *
     * <p>旧实现把超长参数压成 {@code Integer.toHexString(text.hashCode()) + "L" + length}。
     * {@code String.hashCode()} 是 32 位多项式哈希，碰撞可以**直接构造**（"Aa" 与 "BB" 同哈希），
     * 嵌进相同前后缀后整串哈希与长度都相同 —— 两个不同查询就会命中同一个键、互相返回对方的结果。
     * 现在改用 SHA-256 截断。</p>
     */
    @Test
    void longArgsWithCollidingStringHashCodeMustNotShareCacheKey() throws Throwable {
        String prefix = "x".repeat(40);
        String suffix = "y".repeat(24);
        String first = prefix + "Aa" + suffix;
        String second = prefix + "BB" + suffix;

        // 前提成立：两个字符串在 Java 哈希下确实碰撞，且长度一致
        assertEquals(first.hashCode(), second.hashCode());
        assertEquals(first.length(), second.length());
        assertTrue(first.length() > 64);

        SiteCacheable annotation = cacheableAnnotation(10L, java.util.concurrent.TimeUnit.MINUTES);
        when(siteCacheManager.get(anyString(), eq(Object.class))).thenReturn(null);

        when(joinPoint.getArgs()).thenReturn(new Object[] { first });
        when(joinPoint.proceed()).thenReturn("value-of-first");
        cacheAspect.handleCacheable(joinPoint, annotation);

        when(joinPoint.getArgs()).thenReturn(new Object[] { second });
        when(joinPoint.proceed()).thenReturn("value-of-second");
        cacheAspect.handleCacheable(joinPoint, annotation);

        ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
        verify(siteCacheManager, times(2)).set(keys.capture(), any(), anyLong(), any());
        assertNotEquals(keys.getAllValues().get(0), keys.getAllValues().get(1),
            " hashCode 与长度都相同的两个不同参数，被压成了同一个缓存键");
    }

    /** 为 @SiteCacheable 用例准备一个可回源的调用点 */
    private SiteCacheable cacheableAnnotation(long ttl, java.util.concurrent.TimeUnit unit) {
        org.aspectj.lang.reflect.MethodSignature signature =
            mock(org.aspectj.lang.reflect.MethodSignature.class);
        lenient().when(signature.getParameterNames()).thenReturn(new String[] { "keyword" });
        lenient().when(joinPoint.getSignature()).thenReturn(signature);
        lenient().when(joinPoint.getArgs()).thenReturn(new Object[] { "redis" });
        SiteCacheable annotation = mock(SiteCacheable.class);
        lenient().when(annotation.key()).thenReturn("sitecache:search:#keyword");
        lenient().when(annotation.ttl()).thenReturn(ttl);
        lenient().when(annotation.timeUnit()).thenReturn(unit);
        lenient().when(siteCacheManager.tryAcquireFetch(anyString(), any(), anyLong(), any())).thenReturn(true);
        return annotation;
    }

    /**
     * 空结果必须占位。
     *
     * <p>旧实现只缓存非 null 结果，于是「遍历不存在的 id/slug」可以稳定让每次请求都打穿到数据库；
     * 前台详情接口同时接受数字 ID 与别名，这是可被脚本利用的放大路径。</p>
     */
    @Test
    void nullResultIsCachedAsSentinelAndServedWithoutHittingDatabase() throws Throwable {
        SiteCacheable annotation = cacheableAnnotation(10L, java.util.concurrent.TimeUnit.MINUTES);
        when(joinPoint.proceed()).thenReturn(null);

        Object first = cacheAspect.handleCacheable(joinPoint, annotation);
        assertNull(first);
        verify(siteCacheManager).set(eq("sitecache:search:redis"), eq("__sitecache:null__"),
            longThat(ttl -> ttl > 0 && ttl <= 60), eq(java.util.concurrent.TimeUnit.SECONDS));
    }

    /** 命中占位值时直接返回 null，绝不能再打数据库。 */
    @Test
    void sentinelHitIsServedAsNullWithoutExecutingTarget() throws Throwable {
        SiteCacheable annotation = cacheableAnnotation(10L, java.util.concurrent.TimeUnit.MINUTES);
        when(siteCacheManager.get(anyString(), eq(Object.class))).thenReturn("__sitecache:null__");

        Object result = cacheAspect.handleCacheable(joinPoint, annotation);

        assertNull(result);
        verify(joinPoint, never()).proceed();
    }

    /**
     * TTL 必须带抖动：一次发布清掉整批缓存后，若 TTL 完全相同会在同一刻集中过期形成二次雪崩。
     *
     * <p>抖动要按**秒**计算再写入：曾经先对 10（分钟）做 ±10% 再取整，只有 9/10/11 三档，
     * 绝大多数键仍落在同一个 600 秒上，等于没有抖动。这里除了校验区间，还要求 40 次采样
     * 至少出现 5 个不同取值，确保粒度足够分散。</p>
     */
    @Test
    void cachedTtlIsJitteredInSecondsWithEnoughSpread() throws Throwable {
        SiteCacheable annotation = cacheableAnnotation(10L, java.util.concurrent.TimeUnit.MINUTES);
        when(joinPoint.proceed()).thenReturn("value");

        for (int i = 0; i < 40; i++) {
            cacheAspect.handleCacheable(joinPoint, annotation);
        }

        ArgumentCaptor<Long> ttl = ArgumentCaptor.forClass(Long.class);
        ArgumentCaptor<TimeUnit> unit = ArgumentCaptor.forClass(TimeUnit.class);
        verify(siteCacheManager, times(40)).set(anyString(), eq("value"), ttl.capture(), unit.capture());

        java.util.Set<Long> distinct = new java.util.HashSet<>(ttl.getAllValues());
        for (Long seconds : ttl.getAllValues()) {
            assertTrue(seconds >= 540 && seconds <= 660,
                "TTL 应在 10 分钟的 ±10% 秒数范围内，实际 " + seconds);
        }
        assertTrue(distinct.size() >= 5, "抖动粒度太粗，同批缓存仍会集中过期，采样只得到 " + distinct);
        assertTrue(unit.getAllValues().stream().allMatch(u -> u == TimeUnit.SECONDS),
            "抖动后的 TTL 必须以秒写入，否则分钟取整会抹掉抖动");
    }

    /** 单飞：抢不到回源锁的请求应短暂等待并复用 leader 写入的结果，而不是各自打库。 */
    @Test
    void followerWaitsForLeaderInsteadOfQueryingAgain() throws Throwable {
        SiteCacheable annotation = cacheableAnnotation(10L, java.util.concurrent.TimeUnit.MINUTES);
        // 第一次读未命中 → 抢锁失败 → 轮询时 leader 已写入结果
        when(siteCacheManager.get(anyString(), eq(Object.class))).thenReturn(null, "leader-value");
        when(siteCacheManager.tryAcquireFetch(anyString(), any(), anyLong(), any())).thenReturn(false);

        Object result = cacheAspect.handleCacheable(joinPoint, annotation);

        assertEquals("leader-value", result);
        verify(joinPoint, never()).proceed();
        // 非 leader 不得释放别人的锁
        verify(siteCacheManager, never()).releaseFetch(anyString(), any());
    }

    /** leader 完成后必须释放单飞锁，否则持锁者异常会让该键在 TTL 内一直无人回源。 */
    @Test
    void leaderReleasesFetchLockAfterWriting() throws Throwable {
        SiteCacheable annotation = cacheableAnnotation(10L, java.util.concurrent.TimeUnit.MINUTES);
        when(joinPoint.proceed()).thenReturn("value");

        cacheAspect.handleCacheable(joinPoint, annotation);

        verify(siteCacheManager).releaseFetch(eq("sitecache:search:redis:fetch"), any());
    }

    @Test
    void leaderReleasesFetchLockEvenWhenBusinessCallFails() throws Throwable {
        SiteCacheable annotation = cacheableAnnotation(10L, java.util.concurrent.TimeUnit.MINUTES);
        when(joinPoint.proceed()).thenThrow(new IllegalStateException("查询失败"));

        assertThrows(IllegalStateException.class,
            () -> cacheAspect.handleCacheable(joinPoint, annotation));

        verify(siteCacheManager).releaseFetch(anyString(), any());
    }

    private SiteCacheEvict evictAnnotation(String[] value, String keyPattern, boolean allEntries) {
        SiteCacheEvict annotation = mock(SiteCacheEvict.class);
        lenient().when(annotation.value()).thenReturn(value);
        lenient().when(annotation.keyPattern()).thenReturn(keyPattern);
        lenient().when(annotation.allEntries()).thenReturn(allEntries);
        return annotation;
    }

    @Test
    void testEvictDeletesConfiguredKey() throws Throwable {
        Object result = cacheAspect.handleCacheEvict(joinPoint,
            evictAnnotation(new String[] { CacheConstants.SETTINGS_ALL }, "", false));

        assertEquals("ok", result);
        verify(siteCacheManager).delete(CacheConstants.SETTINGS_ALL);
    }

    @Test
    void testEvictDeletesPatternWhenProvided() throws Throwable {
        cacheAspect.handleCacheEvict(joinPoint,
            evictAnnotation(new String[] {}, "sitecache:tag:*", false));

        verify(siteCacheManager).deleteByPattern("sitecache:tag:*");
    }

    @Test
    void testEvictAllEntries() throws Throwable {
        cacheAspect.handleCacheEvict(joinPoint, evictAnnotation(new String[] {}, "", true));

        verify(siteCacheManager).clearAllCache();
    }

    @Test
    void testEvictStillReturnsResultWhenCacheFails() throws Throwable {
        doThrow(new RuntimeException("redis down")).when(siteCacheManager)
            .delete(CacheConstants.SETTINGS_ALL);
        when(joinPoint.proceed()).thenReturn("ok");

        // 缓存清除失败不应影响业务结果，也不能再次执行目标方法
        Object result = cacheAspect.handleCacheEvict(joinPoint,
            evictAnnotation(new String[] { CacheConstants.SETTINGS_ALL }, "", false));

        assertEquals("ok", result);
        verify(joinPoint, times(1)).proceed();
    }

    @Test
    void testBusinessExceptionPropagatesWithoutSecondExecution() throws Throwable {
        when(joinPoint.proceed()).thenThrow(new IllegalStateException("业务失败"));

        assertThrows(IllegalStateException.class, () -> cacheAspect.handleCacheEvict(joinPoint,
            evictAnnotation(new String[] { CacheConstants.SETTINGS_ALL }, "", false)));

        // 关键回归：业务异常必须原样上抛，不能像旧实现那样 catch 后再 proceed 一次
        verify(joinPoint, times(1)).proceed();
        verifyNoInteractions(siteCacheManager);
    }

    @Test
    void testCacheableBusinessExceptionIsNotRetried() throws Throwable {
        org.aspectj.lang.reflect.MethodSignature signature = mock(org.aspectj.lang.reflect.MethodSignature.class);
        when(signature.getParameterNames()).thenReturn(new String[] { "keyword" });
        when(joinPoint.getSignature()).thenReturn(signature);
        when(joinPoint.getArgs()).thenReturn(new Object[] { "redis" });
        when(joinPoint.proceed()).thenThrow(new IllegalStateException("查询失败"));
        SiteCacheable annotation = mock(SiteCacheable.class);
        when(annotation.key()).thenReturn("sitecache:search:#keyword");

        assertThrows(IllegalStateException.class,
            () -> cacheAspect.handleCacheable(joinPoint, annotation));

        verify(joinPoint, times(1)).proceed();
        verify(siteCacheManager, never()).set(anyString(), any(), anyLong(), any());
    }

    @Test
    void testCacheReadFailureFallsBackToSingleExecution() throws Throwable {
        org.aspectj.lang.reflect.MethodSignature signature = mock(org.aspectj.lang.reflect.MethodSignature.class);
        when(signature.getParameterNames()).thenReturn(new String[] { "keyword" });
        when(joinPoint.getSignature()).thenReturn(signature);
        when(joinPoint.getArgs()).thenReturn(new Object[] { "redis" });
        when(siteCacheManager.get(anyString(), eq(Object.class))).thenThrow(new RuntimeException("redis down"));
        when(joinPoint.proceed()).thenReturn("fresh");
        SiteCacheable annotation = mock(SiteCacheable.class);
        when(annotation.key()).thenReturn("sitecache:search:#keyword");
        when(annotation.ttl()).thenReturn(10L);
        when(annotation.timeUnit()).thenReturn(java.util.concurrent.TimeUnit.MINUTES);

        Object result = cacheAspect.handleCacheable(joinPoint, annotation);

        assertEquals("fresh", result);
        verify(joinPoint, times(1)).proceed();
    }

    @Test
    void cacheKeyMustIncludeActivePage() throws Exception {
        com.github.pagehelper.PageHelper.startPage(2, 5);
        try {
            // 分页信息在 PageHelper 线程变量里，直接验证键拼接工具
            String key = (String) invokePrivate("appendPageInfo", new Class<?>[] { String.class },
                new Object[] { "zhi:search:redis:null" });
            assertTrue(key.endsWith(":p2:s5"), "分页参数在 PageHelper 线程变量里，必须并进缓存键，否则第 2 页命中第 1 页：" + key);
        } finally {
            com.github.pagehelper.PageHelper.clearPage();
        }
    }

    @Test
    void cacheKeyMustNotEmbedHugeContent() throws Exception {
        String huge = "x".repeat(50_000);
        String fragment = (String) invokePrivate("keyFragment", new Class<?>[] { Object.class }, new Object[] { huge });

        assertTrue(fragment.length() <= 80, "长对象（如含正文的 Article.toString()）只应入哈希：" + fragment.length());
        // s = SHA-256 前缀（旧实现用 h + String.hashCode，碰撞可构造，见下面的回归用例）
        assertTrue(fragment.startsWith("s"), fragment);

        String other = (String) invokePrivate("keyFragment", new Class<?>[] { Object.class }, new Object[] { huge + "y" });
        assertNotEquals(fragment, other, "不同参数必须得到不同的键片段");
        assertEquals("null", invokePrivate("keyFragment", new Class<?>[] { Object.class }, new Object[] { null }));
        assertEquals("short", invokePrivate("keyFragment", new Class<?>[] { Object.class }, new Object[] { "short" }));
    }

    private Object invokePrivate(String name, Class<?>[] types, Object[] args) throws Exception {
        java.lang.reflect.Method method = CacheAspect.class.getDeclaredMethod(name, types);
        method.setAccessible(true);
        return method.invoke(cacheAspect, args);
    }

    @Test
    void buildCacheKeyMustWirePageInfoAndHashLongArgs() throws Exception {
        org.aspectj.lang.reflect.MethodSignature signature = mock(org.aspectj.lang.reflect.MethodSignature.class);
        when(signature.getParameterNames()).thenReturn(new String[] { "keyword", "article" });
        when(joinPoint.getSignature()).thenReturn(signature);
        String hugeFilter = "filter-" + "x".repeat(5_000);
        when(joinPoint.getArgs()).thenReturn(new Object[] { "redis", hugeFilter });

        com.github.pagehelper.PageHelper.startPage(3, 20);
        String page3;
        try {
            page3 = (String) invokePrivate("buildCacheKey",
                new Class<?>[] { ProceedingJoinPoint.class, String.class },
                new Object[] { joinPoint, "zhi:search:#keyword:#article" });
        } finally {
            com.github.pagehelper.PageHelper.clearPage();
        }

        assertTrue(page3.contains("redis"), page3);
        assertTrue(page3.endsWith(":p3:s20"), "第 3 页必须与第 1 页不同键：" + page3);
        assertTrue(page3.length() < 200, "长参数只应入哈希，键不能膨胀：" + page3.length());

        String noPage = (String) invokePrivate("buildCacheKey",
            new Class<?>[] { ProceedingJoinPoint.class, String.class },
            new Object[] { joinPoint, "zhi:search:#keyword:#article" });
        assertFalse(noPage.contains(":p3:s20"), "无分页时不应带页码：" + noPage);
    }

    @Test
    void overlappingParameterNamesDoNotCorruptEachOther() throws Exception {
        org.aspectj.lang.reflect.MethodSignature signature = mock(org.aspectj.lang.reflect.MethodSignature.class);
        when(signature.getParameterNames()).thenReturn(new String[] { "id", "idList" });
        when(joinPoint.getSignature()).thenReturn(signature);
        when(joinPoint.getArgs()).thenReturn(new Object[] { "1", "[2,3]" });

        String key = (String) invokePrivate("buildCacheKey",
            new Class<?>[] { ProceedingJoinPoint.class, String.class },
            new Object[] { joinPoint, "sitecache:x:#id:#idList" });

        // 旧实现先替换 #id 会把 #idList 破坏成 1List；这里必须保持完整占位符语义
        assertTrue(key.startsWith("sitecache:x:1:[2,3]"), key);
        assertFalse(key.contains("idList"), key);
    }
}
