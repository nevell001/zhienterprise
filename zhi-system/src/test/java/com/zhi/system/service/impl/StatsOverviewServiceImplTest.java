package com.zhi.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.zhi.common.core.domain.entity.SysUser;
import com.zhi.system.domain.Article;
import com.zhi.system.domain.Comment;
import com.zhi.system.domain.vo.StatsOverviewVo;
import com.zhi.system.service.IArticleService;
import com.zhi.system.service.ICategoryService;
import com.zhi.system.service.ICommentService;
import com.zhi.system.service.ISysUserService;
import com.zhi.system.service.ITagService;

/**
 * 数据概览的唯一实现。
 *
 * <p>要点有三：① 计数一律走 COUNT，不再把分类/标签整表读进内存数行数；
 * ② 前后台共用同一份算法，避免「后台首页和前台首页数字不一样」；
 * ③ 前台口径不得下发账号规模，且只统计已发布内容与已通过审核的评论。</p>
 */
@ExtendWith(MockitoExtension.class)
class StatsOverviewServiceImplTest {

    @Mock
    private IArticleService articleService;

    @Mock
    private ICategoryService categoryService;

    @Mock
    private ITagService tagService;

    @Mock
    private ICommentService commentService;

    @Mock
    private ISysUserService userService;

    @InjectMocks
    private StatsOverviewServiceImpl statsOverviewService;

    private void stubCounts() {
        when(articleService.selectArticleCount(any(Article.class))).thenReturn(11L);
        when(articleService.selectTotalViewCount()).thenReturn(9000L);
        when(categoryService.selectCategoryCount(any())).thenReturn(7L);
        when(tagService.selectTagCount(any())).thenReturn(19L);
        when(commentService.selectCommentCount(any(Comment.class))).thenReturn(5L);
    }

    @Test
    void adminOverviewUsesCountQueriesAndIncludesUserScale() {
        stubCounts();
        when(userService.selectUserCount(any(SysUser.class))).thenReturn(3L);

        StatsOverviewVo vo = statsOverviewService.adminOverview();

        assertEquals(11L, vo.getArticleCount());
        assertEquals(7L, vo.getCategoryCount());
        assertEquals(19L, vo.getTagCount());
        assertEquals(5L, vo.getCommentCount());
        assertEquals(9000L, vo.getTotalViews());
        assertEquals(3L, vo.getUserCount());
        // 旧键名兼容：viewCount 与 totalViews 同值
        assertEquals(9000L, vo.getViewCount());
        // 分类与标签必须是 COUNT，不允许 selectXxxList(...).size()
        verify(categoryService).selectCategoryCount(any());
        verify(tagService).selectTagCount(any());
    }

    /** 后台概览统计全部未删除内容（含草稿），所以查询条件不得预设状态。 */
    @Test
    void adminOverviewCountsAllArticleStates() {
        stubCounts();
        when(userService.selectUserCount(any(SysUser.class))).thenReturn(3L);

        statsOverviewService.adminOverview();

        ArgumentCaptor<Article> articleQuery = ArgumentCaptor.forClass(Article.class);
        verify(articleService).selectArticleCount(articleQuery.capture());
        assertNull(articleQuery.getValue().getStatus());

        ArgumentCaptor<SysUser> userQuery = ArgumentCaptor.forClass(SysUser.class);
        verify(userService).selectUserCount(userQuery.capture());
        assertEquals("0", userQuery.getValue().getStatus(), "只统计正常状态账号");
    }

    /** 前台概览：只算已发布与已审核，且绝不下发账号数量。 */
    @Test
    void publicOverviewIsRestrictedToPublishedContent() {
        stubCounts();

        StatsOverviewVo vo = statsOverviewService.publicOverview();

        ArgumentCaptor<Article> articleQuery = ArgumentCaptor.forClass(Article.class);
        verify(articleService).selectArticleCount(articleQuery.capture());
        assertEquals(1L, articleQuery.getValue().getStatus());

        ArgumentCaptor<Comment> commentQuery = ArgumentCaptor.forClass(Comment.class);
        verify(commentService).selectCommentCount(commentQuery.capture());
        assertEquals("1", commentQuery.getValue().getStatus());

        assertNull(vo.getUserCount(), "前台不得暴露站点账号规模");
        verify(userService, org.mockito.Mockito.never()).selectUserCount(any());
    }

    @Test
    void nullResultsFromServicesDoNotBlowUp() {
        when(articleService.selectArticleCount(any(Article.class))).thenReturn(null);
        when(articleService.selectTotalViewCount()).thenReturn(null);
        when(categoryService.selectCategoryCount(any())).thenReturn(0L);
        when(tagService.selectTagCount(any())).thenReturn(0L);
        when(commentService.selectCommentCount(any(Comment.class))).thenReturn(null);
        when(userService.selectUserCount(any(SysUser.class))).thenReturn(null);

        StatsOverviewVo vo = statsOverviewService.adminOverview();

        assertEquals(0L, vo.getArticleCount());
        assertEquals(0L, vo.getCommentCount());
        assertEquals(0L, vo.getTotalViews());
        assertTrue(vo.getUserCount() == 0L);
    }
}
