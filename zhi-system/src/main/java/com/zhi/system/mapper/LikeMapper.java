package com.zhi.system.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;

/**
 * 点赞Mapper接口（评论点赞；文章点赞功能已下线）
 *
 * @author nevell
 * @date 2026-09-05
 */
public interface LikeMapper {

    // ---------- 评论点赞 ----------

    public int insertCommentLike(@Param("commentId") Long commentId, @Param("userId") Long userId);

    /** 原子占位：仅在尚无点赞记录时插入（INSERT IGNORE），返回 1=新增，0=已存在 */
    public int insertCommentLikeIfAbsent(@Param("commentId") Long commentId, @Param("userId") Long userId);

    public int deleteCommentLike(@Param("commentId") Long commentId, @Param("userId") Long userId);

    public int existsCommentLike(@Param("commentId") Long commentId, @Param("userId") Long userId);

    /** 读取评论当前点赞数字段 */
    public Long selectCommentLikeCount(@Param("commentId") Long commentId);

    public int changeCommentLikeCount(@Param("commentId") Long commentId, @Param("delta") int delta);

    /** 查询用户已点赞的评论ID集合 */
    public List<Long> selectLikedCommentIds(@Param("userId") Long userId, @Param("commentIds") List<Long> commentIds);

    /** 级联删除评论时清理对应点赞记录 */
    public int deleteCommentLikesByCommentIds(@Param("commentIds") List<Long> commentIds);
}
