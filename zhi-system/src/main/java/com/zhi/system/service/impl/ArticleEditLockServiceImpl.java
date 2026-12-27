package com.zhi.system.service.impl;

import java.util.concurrent.TimeUnit;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.zhi.common.core.redis.RedisCache;
import com.zhi.system.service.IArticleEditLockService;

/**
 * 文章编辑草稿锁实现（Redis 软锁）
 *
 * <p>锁值存 "userId|userName"：续期与释放都校验持锁人，避免后来者把先行者挤出。
 * TTL 到期自动释放，编辑器崩溃不会产生死锁。</p>
 */
@Service
public class ArticleEditLockServiceImpl implements IArticleEditLockService
{
    private static final String LOCK_KEY_PREFIX = "article:edit:lock:";

    @Autowired
    private RedisCache redisCache;

    private String lockKey(Long articleId)
    {
        return LOCK_KEY_PREFIX + articleId;
    }

    @Override
    public ArticleEditLockResult acquire(Long articleId, Long userId, String userName)
    {
        String key = lockKey(articleId);
        String existing = redisCache.getCacheObject(key);
        String lockValue = userId + "|" + (userName == null ? "" : userName);

        ArticleEditLockResult result = new ArticleEditLockResult();
        if (existing == null)
        {
            redisCache.setCacheObject(key, lockValue, LOCK_TTL_MINUTES, TimeUnit.MINUTES);
            result.setHolder("");
            result.setRemainSeconds(LOCK_TTL_MINUTES * 60L);
            return result;
        }

        String existingUserId = existing.split("\\|", 2)[0];
        if (String.valueOf(userId).equals(existingUserId))
        {
            // 自己持锁：续期
            redisCache.setCacheObject(key, lockValue, LOCK_TTL_MINUTES, TimeUnit.MINUTES);
            result.setHolder("");
            result.setRemainSeconds(LOCK_TTL_MINUTES * 60L);
            return result;
        }

        result.setHolder(existing.split("\\|", 2)[1]);
        long expire = redisCache.getExpire(key);
        result.setRemainSeconds(expire > 0 ? expire : 0);
        return result;
    }

    @Override
    public boolean release(Long articleId, Long userId)
    {
        String key = lockKey(articleId);
        String existing = redisCache.getCacheObject(key);
        if (existing == null)
        {
            return true;
        }
        String existingUserId = existing.split("\\|", 2)[0];
        if (!String.valueOf(userId).equals(existingUserId))
        {
            return false;
        }
        return redisCache.deleteObject(key);
    }

    @Override
    public ArticleEditLockResult query(Long articleId)
    {
        String key = lockKey(articleId);
        String existing = redisCache.getCacheObject(key);
        ArticleEditLockResult result = new ArticleEditLockResult();
        if (existing == null)
        {
            result.setHolder("");
            return result;
        }
        result.setHolder(existing.split("\\|", 2)[1]);
        long expire = redisCache.getExpire(key);
        result.setRemainSeconds(expire > 0 ? expire : 0);
        return result;
    }
}
