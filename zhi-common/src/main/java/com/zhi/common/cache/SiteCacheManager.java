package com.zhi.common.cache;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * 站点内容缓存管理器。
 *
 * <p>只保留 {@code CacheAspect} 实际使用的通用读写/失效能力；旧的按业务对象缓存的
 * 辅助方法（cacheArticle/evictTag 等）已无调用方，且其键前缀与独立计数器/限流键冲突，
 * 已清理以免误用。内容缓存统一使用 {@code sitecache:} 命名空间。</p>
 */
@Slf4j
@Component
public class SiteCacheManager {

    private final UnifiedCacheManager unifiedCacheManager;

    @Autowired
    public SiteCacheManager(UnifiedCacheManager unifiedCacheManager) {
        this.unifiedCacheManager = unifiedCacheManager;
    }

    /**
     * 清除所有站点内容缓存（不影响 zhi:* 下的浏览量缓冲/去重/限流键）
     */
    public void clearAllCache() {
        unifiedCacheManager.deleteByPattern("sitecache:*");
        // 设置与友链缓存仍是单独的字面键，不在 sitecache 命名空间内
        unifiedCacheManager.delete(com.zhi.common.constant.CacheConstants.SETTINGS_ALL);
        unifiedCacheManager.delete(com.zhi.common.constant.CacheConstants.FRIEND_LINK_LIST);
        log.info("Cleared all site cache");
    }

    /**
     * 设置缓存
     */
    public void set(String key, Object value, long ttl, TimeUnit timeUnit) {
        unifiedCacheManager.set(key, value, ttl, timeUnit);
    }

    /**
     * 获取缓存
     */
    public <T> T get(String key, Class<T> type) {
        return unifiedCacheManager.get(key, type);
    }

    /**
     * 删除缓存
     */
    public void delete(String key) {
        unifiedCacheManager.delete(key);
    }

    /**
     * 按模式删除缓存
     */
    public void deleteByPattern(String pattern) {
        unifiedCacheManager.deleteByPattern(pattern);
    }
}
