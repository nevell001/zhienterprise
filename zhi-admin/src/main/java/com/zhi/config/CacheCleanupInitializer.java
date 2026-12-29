package com.zhi.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.zhi.common.cache.UnifiedCacheManager;

/**
 * 应用启动时自动清除所有站点相关缓存
 * 解决重启后显示缓存数据的问题
 *
 * @author nevell
 */
@Component
@Order(1) // 确保在其他初始化逻辑之后执行
public class CacheCleanupInitializer implements ApplicationRunner
{
    private static final Logger log = LoggerFactory.getLogger(CacheCleanupInitializer.class);

    @Autowired
    private UnifiedCacheManager unifiedCacheManager;

    @Override
    public void run(ApplicationArguments args) throws Exception
    {
        try
        {
            log.info("========================================");
            log.info("开始清除应用启动时的旧缓存...");

            int clearedCount = 0;

            // 只清内容缓存命名空间：不能清 zhi:*，那会连带清掉尚未落库的浏览量缓冲、
            // 24h 去重以及限流/冷却键（重启不应造成计数或安全限制丢失）
            try {
                unifiedCacheManager.deleteByPattern("sitecache:*");
                unifiedCacheManager.delete(com.zhi.common.constant.CacheConstants.SETTINGS_ALL);
                unifiedCacheManager.delete(com.zhi.common.constant.CacheConstants.FRIEND_LINK_LIST);
                // 只清「站点设置」这一支：zhi:setting:* 是按键读取的开关缓存，重启后数据库才是权威；
                // 仍然不能清整个 zhi:*，那会连带清掉浏览量缓冲、去重与限流/冷却键
                unifiedCacheManager.deleteByPattern(
                    com.zhi.common.constant.CacheConstants.SETTING_VALUE_PREFIX + "*");
                clearedCount++;
                log.info("✓ 已清除内容/设置/友链缓存 (sitecache:* 等)");
            } catch (Exception e) {
                log.warn("清除站点缓存失败: {}", e.getMessage());
            }

            // 清除系统配置缓存
            try {
                unifiedCacheManager.deleteByPattern("sys_config:*");
                clearedCount++;
                log.info("✓ 已清除系统配置缓存 (sys_config:*)");
            } catch (Exception e) {
                log.warn("清除系统配置缓存失败: {}", e.getMessage());
            }

            // 清除字典缓存
            try {
                unifiedCacheManager.deleteByPattern("sys_dict:*");
                clearedCount++;
                log.info("✓ 已清除字典缓存 (sys_dict:*)");
            } catch (Exception e) {
                log.warn("清除字典缓存失败: {}", e.getMessage());
            }

            log.info("缓存清除完成，共清除 {} 类缓存", clearedCount);
            log.info("========================================");

        }
        catch (Exception e)
        {
            log.error("启动时清除缓存失败", e);
            // 不抛出异常，避免影响应用启动
        }
    }
}
