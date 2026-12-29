package com.zhi.system.domain.vo;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 数据概览统计。
 *
 * <p>此前概览数据以 {@code Map<String,Object>} 直出，并且同一个概念有两个键名
 * （{@code viewCount} 与 {@code totalViews}「兼容旧字段名」），前端两份接口各自适配。
 * 现在用显式字段建模，别名字段保留但只在这里定义一次。</p>
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class StatsOverviewVo
{
    /** 文章总数（后台口径：全部未删除；前台口径：仅已发布） */
    private long articleCount;

    /** 分类总数 */
    private long categoryCount;

    /** 标签总数 */
    private long tagCount;

    /** 评论数（前台仅统计已通过审核的） */
    private long commentCount;

    /** 累计浏览量 */
    private long totalViews;

    /** 注册用户/后台账号数；前台公开口径下为 null，不下发敏感规模信息 */
    private Long userCount;

    /**
     * 累计浏览量的旧键名，仅用于兼容既有前端与外部调用。
     *
     * <p>Jackson 会把它与 {@code totalViews} 一起序列化，二者永远同值，
     * 新代码请只读 {@code totalViews}。</p>
     */
    public long getViewCount()
    {
        return totalViews;
    }

    public long getArticleCount()
    {
        return articleCount;
    }

    public void setArticleCount(long articleCount)
    {
        this.articleCount = articleCount;
    }

    public long getCategoryCount()
    {
        return categoryCount;
    }

    public void setCategoryCount(long categoryCount)
    {
        this.categoryCount = categoryCount;
    }

    public long getTagCount()
    {
        return tagCount;
    }

    public void setTagCount(long tagCount)
    {
        this.tagCount = tagCount;
    }

    public long getCommentCount()
    {
        return commentCount;
    }

    public void setCommentCount(long commentCount)
    {
        this.commentCount = commentCount;
    }

    public long getTotalViews()
    {
        return totalViews;
    }

    public void setTotalViews(long totalViews)
    {
        this.totalViews = totalViews;
    }

    public Long getUserCount()
    {
        return userCount;
    }

    public void setUserCount(Long userCount)
    {
        this.userCount = userCount;
    }
}
