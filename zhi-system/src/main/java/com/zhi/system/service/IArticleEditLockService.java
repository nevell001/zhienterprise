package com.zhi.system.service;

/**
 * 文章编辑草稿锁（Redis 软锁，仅提示不阻断）
 *
 * <p>多人同时编辑同一篇文章会互相覆盖：后保存者的整份内容会盖掉先保存者的改动。
 * 软锁不做硬拦截（避免编辑器异常关闭导致死锁把人挡在门外），只在前端给出
 * 「正在被他人编辑」的警示。</p>
 */
public interface IArticleEditLockService
{
    /** 锁 TTL（分钟）：无心跳续期场景下，异常关闭的锁最迟此时自动释放 */
    int LOCK_TTL_MINUTES = 10;

    /**
     * 尝试获取/续期编辑锁
     *
     * @param articleId 文章ID
     * @param userId 当前用户ID
     * @param userName 当前用户昵称（用于他人提示展示）
     * @return holder=当前持锁人昵称（自己持锁时返回空串表示获取成功）；remainSeconds=锁剩余秒数
     */
    ArticleEditLockResult acquire(Long articleId, Long userId, String userName);

    /**
     * 释放编辑锁（仅持锁人可释放）
     *
     * @param articleId 文章ID
     * @param userId 当前用户ID
     * @return 是否释放成功
     */
    boolean release(Long articleId, Long userId);

    /**
     * 查询当前持锁人
     *
     * @param articleId 文章ID
     * @return holder=持锁人昵称（无锁返回空串）；remainSeconds=剩余秒数
     */
    ArticleEditLockResult query(Long articleId);

    /** 锁状态结果 */
    class ArticleEditLockResult
    {
        private String holder = "";

        private long remainSeconds;

        public String getHolder()
        {
            return holder;
        }

        public void setHolder(String holder)
        {
            this.holder = holder;
        }

        public long getRemainSeconds()
        {
            return remainSeconds;
        }

        public void setRemainSeconds(long remainSeconds)
        {
            this.remainSeconds = remainSeconds;
        }
    }
}
