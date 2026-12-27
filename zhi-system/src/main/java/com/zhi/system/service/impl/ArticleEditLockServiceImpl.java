package com.zhi.system.service.impl;

import java.util.concurrent.TimeUnit;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.zhi.common.cache.UnifiedCacheManager;
import com.zhi.system.service.IArticleEditLockService;

/**
 * 文章编辑草稿锁实现（Redis 软锁，仅提示不阻断）
 *
 * <p>锁值存 "userId|userName"。获取用 SET NX EX 原子抢占；续期/释放用 Lua CAS
 * 校验持锁人，避免并发下两个人都认为抢到锁、或旧持锁人误删新持锁人的键。</p>
 */
@Service
public class ArticleEditLockServiceImpl implements IArticleEditLockService
{
    private static final String LOCK_KEY_PREFIX = "article:edit:lock:";

    @Autowired
    private UnifiedCacheManager cacheManager;

    private String lockKey(Long articleId)
    {
        return LOCK_KEY_PREFIX + articleId;
    }

    private String lockValue(Long userId, String userName)
    {
        return userId + "|" + (userName == null ? "" : userName);
    }

    @Override
    public ArticleEditLockResult acquire(Long articleId, Long userId, String userName)
    {
        String key = lockKey(articleId);
        String lockValue = lockValue(userId, userName);

        ArticleEditLockResult result = new ArticleEditLockResult();
        if (cacheManager.setIfAbsent(key, lockValue, LOCK_TTL_MINUTES, TimeUnit.MINUTES))
        {
            result.setHolder("");
            result.setRemainSeconds(LOCK_TTL_MINUTES * 60L);
            return result;
        }

        String existing = cacheManager.get(key, String.class);
        if (existing == null)
        {
            // 恰好在 SET NX 与 GET 之间过期：再原子抢一次，仍失败则按空锁返回（软锁不阻断编辑）
            if (cacheManager.setIfAbsent(key, lockValue, LOCK_TTL_MINUTES, TimeUnit.MINUTES))
            {
                result.setHolder("");
                result.setRemainSeconds(LOCK_TTL_MINUTES * 60L);
                return result;
            }
            existing = cacheManager.get(key, String.class);
            if (existing == null)
            {
                result.setHolder("");
                result.setRemainSeconds(0);
                return result;
            }
        }

        String[] parts = existing.split("\\|", 2);
        if (String.valueOf(userId).equals(parts[0]))
        {
            // 自己持锁：CAS 续期；若键已易主则重新读取当前持锁人
            if (cacheManager.compareAndExpire(key, existing, LOCK_TTL_MINUTES, TimeUnit.MINUTES))
            {
                result.setHolder("");
                result.setRemainSeconds(LOCK_TTL_MINUTES * 60L);
                return result;
            }
            existing = cacheManager.get(key, String.class);
            if (existing == null)
            {
                result.setHolder("");
                result.setRemainSeconds(0);
                return result;
            }
            parts = existing.split("\\|", 2);
        }

        result.setHolder(parts.length > 1 ? parts[1] : "");
        long expire = cacheManager.getExpire(key);
        result.setRemainSeconds(expire > 0 ? expire : 0);
        return result;
    }

    @Override
    public boolean release(Long articleId, Long userId)
    {
        String key = lockKey(articleId);
        String existing = cacheManager.get(key, String.class);
        if (existing == null)
        {
            return true;
        }
        String existingUserId = existing.split("\\|", 2)[0];
        if (!String.valueOf(userId).equals(existingUserId))
        {
            return false;
        }
        // CAS 删除：避免在“读到持锁人”与“删除”之间锁过期并被新持锁人取得
        if (cacheManager.compareAndDelete(key, existing))
        {
            return true;
        }
        return cacheManager.get(key, String.class) == null;
    }

    @Override
    public ArticleEditLockResult query(Long articleId)
    {
        String key = lockKey(articleId);
        String existing = cacheManager.get(key, String.class);
        ArticleEditLockResult result = new ArticleEditLockResult();
        if (existing == null)
        {
            result.setHolder("");
            return result;
        }
        String[] parts = existing.split("\\|", 2);
        result.setHolder(parts.length > 1 ? parts[1] : "");
        long expire = cacheManager.getExpire(key);
        result.setRemainSeconds(expire > 0 ? expire : 0);
        return result;
    }
}
