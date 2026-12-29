package com.zhi.system.service.impl;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.zhi.common.core.domain.entity.SysUser;
import com.zhi.system.domain.Article;
import com.zhi.system.domain.Category;
import com.zhi.system.domain.Comment;
import com.zhi.system.domain.Tag;
import com.zhi.system.domain.vo.StatsOverviewVo;
import com.zhi.system.service.IArticleService;
import com.zhi.system.service.ICategoryService;
import com.zhi.system.service.ICommentService;
import com.zhi.system.service.IStatsOverviewService;
import com.zhi.system.service.ISysUserService;
import com.zhi.system.service.ITagService;

/**
 * 数据概览统计业务层处理。
 *
 * <p>所有计数一律走 {@code COUNT(*)} 查询，不把表读进内存数行数：旧实现里后台概览用
 * {@code categoryService.selectCategoryList(new Category()).size()} 与
 * {@code tagService.selectTagList(new Tag()).size()}，而前台概览用的是对应的
 * {@code selectCategoryCount}/{@code selectTagCount} —— 同一个数字两套算法。</p>
 */
@Service
public class StatsOverviewServiceImpl implements IStatsOverviewService
{
    /** 文章状态：已发布 */
    private static final long ARTICLE_STATUS_PUBLISHED = 1L;

    /** 评论状态：已通过审核 */
    private static final String COMMENT_STATUS_APPROVED = "1";

    /** 账号状态：正常 */
    private static final String USER_STATUS_NORMAL = "0";

    @Autowired
    private IArticleService articleService;

    @Autowired
    private ICategoryService categoryService;

    @Autowired
    private ITagService tagService;

    @Autowired
    private ICommentService commentService;

    @Autowired
    private ISysUserService userService;

    @Override
    public StatsOverviewVo adminOverview()
    {
        StatsOverviewVo vo = baseCounts(false);

        SysUser userQuery = new SysUser();
        userQuery.setStatus(USER_STATUS_NORMAL);
        Long userCount = userService.selectUserCount(userQuery);
        vo.setUserCount(userCount == null ? 0L : userCount);
        return vo;
    }

    @Override
    public StatsOverviewVo publicOverview()
    {
        // 前台口径：只展示已发布文章与已通过审核的评论，且不暴露站点账号规模
        return baseCounts(true);
    }

    private StatsOverviewVo baseCounts(boolean publishedOnly)
    {
        StatsOverviewVo vo = new StatsOverviewVo();

        Article articleQuery = new Article();
        if (publishedOnly)
        {
            articleQuery.setStatus(ARTICLE_STATUS_PUBLISHED);
        }
        vo.setArticleCount(nullToZero(articleService.selectArticleCount(articleQuery)));
        vo.setCommentCount(nullToZero(commentService.selectCommentCount(
            publishedOnly ? approvedCommentQuery() : new Comment())));
        vo.setCategoryCount(categoryService.selectCategoryCount(new Category()));
        vo.setTagCount(tagService.selectTagCount(new Tag()));
        vo.setTotalViews(nullToZero(articleService.selectTotalViewCount()));
        return vo;
    }

    private Comment approvedCommentQuery()
    {
        Comment comment = new Comment();
        comment.setStatus(COMMENT_STATUS_APPROVED);
        return comment;
    }

    private long nullToZero(Long value)
    {
        return value == null ? 0L : value;
    }
}
