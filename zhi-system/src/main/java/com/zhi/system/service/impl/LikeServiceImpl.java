package com.zhi.system.service.impl;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.zhi.system.mapper.LikeMapper;
import com.zhi.system.service.ILikeService;

/**
 * 点赞Service实现（评论点赞；文章点赞功能已下线）
 *
 * <p>以 zhi_comment_like 记录表为准做幂等去重与取消，
 * zhi_comment.like_count 作为展示计数同步增减。</p>
 *
 * @author nevell
 * @date 2026-09-05
 */
@Service
public class LikeServiceImpl implements ILikeService
{
    @Autowired
    private LikeMapper likeMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> toggleCommentLike(Long userId, Long commentId)
    {
        Map<String, Object> result = new HashMap<>();
        if (userId == null || commentId == null)
        {
            result.put("liked", false);
            result.put("likeCount", 0L);
            return result;
        }

        Long current = likeMapper.selectCommentLikeCount(commentId);
        if (current == null)
        {
            result.put("liked", false);
            result.put("likeCount", 0L);
            return result;
        }

        boolean liked;
        // 先原子占位：依赖唯一键 (comment_id, user_id)，并发重复点赞只有一个请求能插入成功
        if (likeMapper.insertCommentLikeIfAbsent(commentId, userId) == 1)
        {
            likeMapper.changeCommentLikeCount(commentId, 1);
            liked = true;
        }
        else
        {
            // 已点赞 → 取消；只有真正删掉一行才扣减计数，并发已取消时不再重复扣减
            if (likeMapper.deleteCommentLike(commentId, userId) == 1)
            {
                likeMapper.changeCommentLikeCount(commentId, -1);
            }
            liked = false;
        }

        result.put("liked", liked);
        result.put("likeCount", safeCount(likeMapper.selectCommentLikeCount(commentId)));
        return result;
    }

    @Override
    public List<Long> getLikedCommentIds(Long userId, List<Long> commentIds)
    {
        if (userId == null || commentIds == null || commentIds.isEmpty())
        {
            return java.util.Collections.emptyList();
        }
        return likeMapper.selectLikedCommentIds(userId, commentIds);
    }

    private long safeCount(Long count)
    {
        return count == null ? 0L : count.longValue();
    }
}
