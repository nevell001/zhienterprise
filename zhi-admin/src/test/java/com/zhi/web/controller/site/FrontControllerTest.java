package com.zhi.web.controller.site;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhi.common.core.domain.entity.SysUser;
import com.zhi.common.core.domain.model.LoginUser;
import com.zhi.framework.config.properties.PermitAllUrlProperties;
import com.zhi.system.domain.Article;
import com.zhi.system.domain.Category;
import com.zhi.system.domain.Comment;
import com.zhi.system.domain.Tag;
import com.zhi.system.service.IArticleService;
import com.zhi.system.service.ICategoryService;
import com.zhi.system.service.ICommentService;
import com.zhi.system.service.ISettingService;
import com.zhi.system.service.ITagService;
import com.zhi.system.service.IVisitLogService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 博客前台接口单元测试
 * 覆盖 /api/comment 的服务端校验与提交链路，以及 /api/stats/overview 公开统计
 */
class FrontControllerTest
{
    private IArticleService articleService;
    private ICategoryService categoryService;
    private ICommentService commentService;
    private ISettingService settingService;
    private ITagService tagService;
    private IVisitLogService visitLogService;
    private com.zhi.system.service.IStatsOverviewService statsOverviewService;
    private FrontController controller;
    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp()
    {
        articleService = mock(IArticleService.class);
        categoryService = mock(ICategoryService.class);
        commentService = mock(ICommentService.class);
        settingService = mock(ISettingService.class);
        tagService = mock(ITagService.class);
        visitLogService = mock(IVisitLogService.class);
        statsOverviewService = mock(com.zhi.system.service.IStatsOverviewService.class);

        controller = new FrontController();
        ReflectionTestUtils.setField(controller, "articleService", articleService);
        ReflectionTestUtils.setField(controller, "categoryService", categoryService);
        ReflectionTestUtils.setField(controller, "commentService", commentService);
        ReflectionTestUtils.setField(controller, "settingService", settingService);
        ReflectionTestUtils.setField(controller, "tagService", tagService);
        ReflectionTestUtils.setField(controller, "visitLogService", visitLogService);
        ReflectionTestUtils.setField(controller, "statsOverviewService", statsOverviewService);

        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
        objectMapper = new ObjectMapper();
    }

    @Test
    void addCommentShouldBeRejectedWhenCommentDisabled() throws Exception
    {
        when(settingService.selectSettingValueByKey("comment_enabled")).thenReturn("false");

        perform(validComment())
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(500))
            .andExpect(jsonPath("$.msg").value("评论功能已关闭"));

        verify(commentService, never()).insertComment(any(Comment.class));
    }

    @Test
    void searchShouldBeRejectedWhenSearchDisabled() throws Exception
    {
        when(settingService.selectSettingValueByKey("search_enabled")).thenReturn("0");

        mockMvc.perform(get("/api/article/search").param("keyword", "test"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(500))
            .andExpect(jsonPath("$.msg").value("搜索功能已关闭"))
            .andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void rssShouldUseCanonicalPathsAndEscapeXml() throws Exception
    {
        when(settingService.selectSettingValueByKey("blog_url"))
            .thenReturn("https://example.com/?a=1&b=2");
        when(settingService.selectSettingValueByKey("blog_name")).thenReturn("A]]>B");
        when(settingService.selectSettingValueByKey("blog_desc")).thenReturn("站点描述");
        when(articleService.selectArticleList(any(Article.class))).thenReturn(List.of(
            rssArticle(10L, "业务", "business", "biz-slug"),
            rssArticle(11L, "方案", "solution", null),
            rssArticle(12L, "新闻", "news", "news-slug")));

        MockHttpServletResponse response = new MockHttpServletResponse();
        controller.getRssFeed(response);

        String xml = response.getContentAsString();
        assertTrue(xml.contains("<title><![CDATA[A]]]]><![CDATA[>B]]></title>"),
            "CDATA 必须安全拆分 ]]>，否则 XML 失效：" + xml);
        assertTrue(xml.contains(
            "<link>https://example.com/?a=1&amp;b=2/business/biz-slug</link>"),
            "业务内容必须指向 /business/{slug} 且 URL 正确转义：" + xml);
        assertTrue(xml.contains("<link>https://example.com/?a=1&amp;b=2/solutions/11</link>"),
            "无 slug 的解决方案必须回退数字 ID：" + xml);
        assertTrue(xml.contains("<link>https://example.com/?a=1&amp;b=2/article/news-slug</link>"),
            "资讯仍走 /article/{slug}：" + xml);
    }

    /**
     * 前台概览必须走「公开口径」，且不得出现账号规模。
     *
     * <p>计数口径本身由 {@code StatsOverviewServiceImplTest} 覆盖；这里守的是控制器最容易犯的两件事：
     * 误调后台口径（会把草稿/未审核计数暴露给匿名请求），以及把 {@code userCount} 序列化出去。
     * VO 上的 {@code @JsonInclude(NON_NULL)} 保证 null 字段整体缺席，而不是输出 {@code "userCount":null}。</p>
     */
    @Test
    void statsOverviewShouldExposePublicCountersOnly() throws Exception
    {
        com.zhi.system.domain.vo.StatsOverviewVo vo = new com.zhi.system.domain.vo.StatsOverviewVo();
        vo.setArticleCount(12L);
        vo.setCommentCount(34L);
        vo.setCategoryCount(2L);
        vo.setTagCount(1L);
        vo.setTotalViews(567L);
        when(statsOverviewService.publicOverview()).thenReturn(vo);

        mockMvc.perform(get("/api/stats/overview"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200))
            .andExpect(jsonPath("$.data.articleCount").value(12))
            .andExpect(jsonPath("$.data.categoryCount").value(2))
            .andExpect(jsonPath("$.data.tagCount").value(1))
            .andExpect(jsonPath("$.data.commentCount").value(34))
            .andExpect(jsonPath("$.data.totalViews").value(567))
            .andExpect(jsonPath("$.data.viewCount").value(567))
            // 公开接口不得泄露注册用户数等后台信息
            .andExpect(jsonPath("$.data.userCount").doesNotExist());

        // 关键：绝不允许走后台口径（那会带出草稿计数与账号规模）
        verify(statsOverviewService).publicOverview();
        verify(statsOverviewService, never()).adminOverview();
    }

    @Test
    void addCommentShouldRejectMissingArticleId() throws Exception
    {
        Comment comment = validComment();
        comment.setArticleId(null);

        perform(comment)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(500));

        verify(commentService, never()).insertComment(any(Comment.class));
    }

    @Test
    void addCommentShouldRejectEmptyContent() throws Exception
    {
        Comment comment = validComment();
        comment.setContent("   ");

        perform(comment)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(500));

        verify(commentService, never()).insertComment(any(Comment.class));
    }

    @Test
    void addCommentShouldRejectContentTooLong() throws Exception
    {
        Comment comment = validComment();
        comment.setContent("a".repeat(501));

        perform(comment)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(500));

        verify(commentService, never()).insertComment(any(Comment.class));
    }

    @Test
    void addCommentShouldRejectMissingNickname() throws Exception
    {
        Comment comment = validComment();
        comment.setNickname("  ");

        perform(comment)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(500));

        verify(commentService, never()).insertComment(any(Comment.class));
    }

    @Test
    void addCommentShouldSubmitWithReviewStatusByDefault() throws Exception
    {
        Comment comment = validComment();
        when(commentService.insertComment(any(Comment.class))).thenReturn(1);

        perform(comment)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200));

        verify(commentService).insertComment(any(Comment.class));
    }

    /**
     * 登录用户（含新注册的博客用户）提交评论时不带昵称：应按账号信息补全后放行。
     * 曾经补全写在校验之后，登录态评论一律被拒成"昵称不能为空"。
     */
    @Test
    void addCommentShouldFillNicknameFromAccountWhenLoggedIn() throws Exception
    {
        Comment comment = validComment();
        comment.setNickname(null);
        when(commentService.insertComment(any(Comment.class))).thenReturn(1);

        SysUser account = new SysUser();
        account.setNickName("新注册用户");
        LoginUser loginUser = new LoginUser(100L, null, account, null);
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(loginUser, null, List.of()));
        try
        {
            perform(comment)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        }
        finally
        {
            SecurityContextHolder.clearContext();
        }

        ArgumentCaptor<Comment> captor = ArgumentCaptor.forClass(Comment.class);
        verify(commentService).insertComment(captor.capture());
        assertEquals("新注册用户", captor.getValue().getNickname());
        assertEquals(100L, captor.getValue().getUserId());
    }

    /**
     * 匿名提交必须丢弃客户端传来的 userId。
     *
     * <p>旧逻辑只在字段为空时补登录用户，于是 {@code POST /api/comment} 带上
     * {@code "userId":1} 就能把评论挂到管理员名下：前台评论列表按 user_id 关联 sys_user
     * 取头像/昵称，垃圾内容会顶着真实账号的身份出现；而「修改/删除本人评论」也以该字段
     * 判归属，被冒充的账号反而能改删这条内容。留言接口早已按认证态覆写，评论这里是漏项。</p>
     */
    @Test
    void addCommentShouldDiscardClientSuppliedUserIdWhenAnonymous() throws Exception
    {
        Comment comment = validComment();
        comment.setUserId(1L);
        when(commentService.insertComment(any(Comment.class))).thenReturn(1);

        perform(comment)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200));

        ArgumentCaptor<Comment> captor = ArgumentCaptor.forClass(Comment.class);
        verify(commentService).insertComment(captor.capture());
        assertNull(captor.getValue().getUserId(), "匿名评论的归属必须为空，不能由客户端指定");
    }

    /** 登录态同理按会话覆盖归属；create_time 也归服务端，伪造时间会打乱楼层排序与审核。 */
    @Test
    void addCommentShouldOwnUserIdAndTimestampServerSide() throws Exception
    {
        Comment comment = validComment();
        comment.setUserId(999L);
        comment.setCreateTime(new java.util.Date(0L));
        when(commentService.insertComment(any(Comment.class))).thenReturn(1);

        SysUser account = new SysUser();
        account.setNickName("登录用户");
        LoginUser loginUser = new LoginUser(100L, null, account, null);
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(loginUser, null, List.of()));
        try
        {
            perform(comment)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        }
        finally
        {
            SecurityContextHolder.clearContext();
        }

        ArgumentCaptor<Comment> captor = ArgumentCaptor.forClass(Comment.class);
        verify(commentService).insertComment(captor.capture());
        assertEquals(100L, captor.getValue().getUserId(), "归属应取会话用户，而非请求体");
        assertNull(captor.getValue().getCreateTime(), "create_time 应由服务端/数据库决定");
    }

    private ResultActions perform(Comment comment)
        throws Exception
    {
        return mockMvc.perform(post("/api/comment")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(comment)));
    }

    private Comment validComment()
    {
        Comment comment = new Comment();
        comment.setArticleId(1L);
        comment.setNickname("测试用户");
        comment.setContent("这是一条测试评论");
        return comment;
    }

    @Test
    void articleCommentsShouldNotExposeEmail() throws Exception
    {
        Comment comment = new Comment();
        comment.setId(1L);
        comment.setArticleId(1L);
        comment.setNickname("访客");
        comment.setContent("你好");
        comment.setEmail("secret@example.com"); // 实体即便带 email，前台接口也不允许输出
        when(commentService.selectFrontCommentList(any())).thenReturn(List.of(comment), List.of());

        mockMvc.perform(get("/api/comment/article/1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.rows[0].nickname").value("访客"))
            .andExpect(jsonPath("$.rows[0].content").value("你好"))
            .andExpect(jsonPath("$.rows[0].email").doesNotExist());

        // 第一次查顶级评论（分页），第二次查回复用于挂楼层
        verify(commentService, times(2)).selectFrontCommentList(any());
        verify(commentService, never()).selectCommentList(any());
    }

    @Test
    void articleCommentsShouldNestRepliesUnderTheirThreadRoot() throws Exception
    {
        Comment top = comment(10L, 1L, null, "楼主", "沙发");
        Comment reply = comment(11L, 1L, 10L, "访客", "回复");
        Comment nestedReply = comment(12L, 1L, 11L, "路人", "回复的回复"); // 回复的回复也归到同一楼
        Comment otherThreadReply = comment(13L, 1L, null, "误标", "不该出现"); // parentId 为空的"回复"不进列表
        when(commentService.selectFrontCommentList(any()))
            .thenReturn(List.of(top))
            .thenReturn(List.of(reply, nestedReply, otherThreadReply));

        mockMvc.perform(get("/api/comment/article/1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.rows.length()").value(1))
            .andExpect(jsonPath("$.rows[0].id").value(10))
            .andExpect(jsonPath("$.rows[0].replies.length()").value(2))
            .andExpect(jsonPath("$.rows[0].replies[0].id").value(11))
            .andExpect(jsonPath("$.rows[0].replies[1].id").value(12))
            // 分页总数 = 顶级评论数（只有一页一条）
            .andExpect(jsonPath("$.total").value(1));

        ArgumentCaptor<Comment> captor = ArgumentCaptor.forClass(Comment.class);
        verify(commentService, times(2)).selectFrontCommentList(captor.capture());
        Comment topQuery = captor.getAllValues().get(0);
        Comment replyQuery = captor.getAllValues().get(1);
        assertEquals(Boolean.TRUE, topQuery.getParams().get("topLevelOnly"));
        assertEquals("newest", topQuery.getParams().get("sort"));
        assertEquals(Boolean.TRUE, replyQuery.getParams().get("repliesOnly"));
        assertEquals("oldest", replyQuery.getParams().get("sort"));
    }

    @Test
    void articleCommentsShouldNormalizeUnknownSortToNewest() throws Exception
    {
        when(commentService.selectFrontCommentList(any())).thenReturn(List.of());

        mockMvc.perform(get("/api/comment/article/1").param("sort", "id desc; drop table zhi_comment"))
            .andExpect(status().isOk());

        ArgumentCaptor<Comment> captor = ArgumentCaptor.forClass(Comment.class);
        verify(commentService).selectFrontCommentList(captor.capture());
        assertEquals("newest", captor.getValue().getParams().get("sort"));
    }

    @Test
    void articleCommentsShouldPassOldestSortToQuery() throws Exception
    {
        when(commentService.selectFrontCommentList(any())).thenReturn(List.of());

        mockMvc.perform(get("/api/comment/article/1").param("sort", "oldest"))
            .andExpect(status().isOk());

        ArgumentCaptor<Comment> captor = ArgumentCaptor.forClass(Comment.class);
        verify(commentService).selectFrontCommentList(captor.capture());
        assertEquals("oldest", captor.getValue().getParams().get("sort"));
    }

    @Test
    void addCommentShouldRejectReplyToUnknownParent() throws Exception
    {
        Comment comment = validComment();
        comment.setParentId(999L);
        when(commentService.selectCommentById(999L)).thenReturn(null);

        perform(comment)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(500))
            .andExpect(jsonPath("$.msg").value("回复的评论不存在或不属于当前文章"));

        verify(commentService, never()).insertComment(any(Comment.class));
    }

    @Test
    void addCommentShouldRejectReplyFromAnotherArticle() throws Exception
    {
        Comment comment = validComment();
        comment.setParentId(5L);
        when(commentService.selectCommentById(5L)).thenReturn(comment(5L, 2L, null, "别处", "另一篇的评论"));

        perform(comment)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(500))
            .andExpect(jsonPath("$.msg").value("回复的评论不存在或不属于当前文章"));

        verify(commentService, never()).insertComment(any(Comment.class));
    }

    @Test
    void addCommentShouldReturnFreshCommentCountAfterPublish() throws Exception
    {
        Comment comment = validComment();
        when(commentService.insertComment(any(Comment.class))).thenReturn(1);
        when(commentService.selectCommentCount(any(Comment.class))).thenReturn(8L);

        perform(comment)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200))
            .andExpect(jsonPath("$.data.commentCount").value(8));

        ArgumentCaptor<Comment> countCaptor = ArgumentCaptor.forClass(Comment.class);
        verify(commentService).selectCommentCount(countCaptor.capture());
        assertEquals(1L, countCaptor.getValue().getArticleId());
        assertEquals("1", countCaptor.getValue().getStatus());
    }

    @Test
    void deleteMyCommentShouldReturnFreshCommentCount() throws Exception
    {
        Comment existing = comment(5L, 1L, null, "博主", "待删除");
        existing.setUserId(100L);
        when(commentService.selectCommentById(5L)).thenReturn(existing);
        when(commentService.deleteCommentById(5L)).thenReturn(1);
        when(commentService.selectCommentCount(any(Comment.class))).thenReturn(7L);

        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(new LoginUser(100L, null, new SysUser(), null), null, List.of()));
        try
        {
            mockMvc.perform(delete("/api/comment/5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.commentCount").value(7));
        }
        finally
        {
            SecurityContextHolder.clearContext();
        }
    }

    private Comment comment(Long id, Long articleId, Long parentId, String nickname, String content)
    {
        Comment comment = new Comment();
        comment.setId(id);
        comment.setArticleId(articleId);
        comment.setParentId(parentId);
        comment.setNickname(nickname);
        comment.setContent(content);
        return comment;
    }

    /**
     * 回归：核心业务列表要同时展示客户案例（case），前端以 articleTypes=business,case
     * 请求；查询参数必须绑定成 List，否则案例内容在站点上没有列表入口。
     */
    @Test
    void articleListShouldBindMultipleArticleTypes() throws Exception
    {
        when(articleService.selectArticleList(any())).thenReturn(List.of());
        try
        {
            mockMvc.perform(get("/api/article/list").param("articleTypes", "business,case"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

            ArgumentCaptor<Article> captor = ArgumentCaptor.forClass(Article.class);
            verify(articleService).selectArticleList(captor.capture());
            assertEquals(List.of("business", "case"), captor.getValue().getArticleTypes());
            assertEquals(1L, captor.getValue().getStatus(), "前台列表只能查已发布文章");
            assertEquals(0L, captor.getValue().getDelFlag(), "前台列表只能查未删除文章");
        }
        finally
        {
            com.github.pagehelper.PageHelper.clearPage();
        }
    }

    @Test
    void rssShouldLimitToTenArticles() throws Exception
    {
        when(settingService.selectSettingValueByKey(anyString())).thenReturn("博客");
        java.util.concurrent.atomic.AtomicReference<com.github.pagehelper.Page<?>> captured =
            new java.util.concurrent.atomic.AtomicReference<>();
        when(articleService.selectArticleList(any())).thenAnswer(invocation -> {
            captured.set(com.github.pagehelper.PageHelper.getLocalPage());
            return List.of();
        });

        mockMvc.perform(get("/api/rss")).andExpect(status().isOk());

        // 旧实现是把全部已发布文章（含正文）拉进内存再截前 10 条
        assertNotNull(captured.get(), "RSS 必须用 PageHelper 限制条数");
        assertEquals(1, captured.get().getPageNum());
        assertEquals(10, captured.get().getPageSize());
    }

    /**
     * 回归：草稿详情不得增加浏览量 / 写访问明细。
     * 此前 getArticleDetail 先计数再校验 status，直接访问草稿 ID 会污染 PV/UV。
     */
    @Test
    void draftArticleDetailShouldNotCountViews() throws Exception
    {
        Article draft = new Article();
        draft.setId(1L);
        draft.setTitle("草稿文章");
        draft.setStatus(0L);
        draft.setDelFlag(0L);
        when(articleService.selectArticleById(1L)).thenReturn(draft);
        when(settingService.selectSettingValueByKey("view_count_enabled")).thenReturn("true");

        mockMvc.perform(get("/api/article/1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(500))
            .andExpect(jsonPath("$.msg").value("文章未发布"));

        verify(articleService, never()).addViewCount(anyLong(), anyString());
        verify(visitLogService, never()).recordVisit(anyString(), anyLong(), anyString(), anyString(), any());
    }

    /**
     * 业务/方案详情复用 /api/article/{key}：访问明细要记实际入口（/solutions/7），
     * 否则统计里所有业务/方案访问都显示成 /article/7。
     */
    @Test
    void articleDetailShouldRecordActualPagePath() throws Exception
    {
        when(articleService.selectArticleById(7L)).thenReturn(publishedArticle(7L));
        when(settingService.selectSettingValueByKey("view_count_enabled")).thenReturn("true");

        mockMvc.perform(get("/api/article/7").param("pagePath", "/solutions/7"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200));

        verify(visitLogService).recordVisit(eq("article"), eq(7L), eq("/solutions/7"), anyString(), any());
    }

    /**
     * 评论接口的请求体已换成白名单 DTO：客户端带上的服务端字段必须直接失效。
     *
     * <p>直接绑定 Comment 实体时，这些字段（status/delFlag/createBy/updateBy/userId）都会被反序列化，
     * 只能依赖控制器逐项覆盖；换 DTO 后从类型层面就不可达，避免将来新增字段时忘记覆盖。</p>
     */
    @Test
    void addCommentShouldIgnoreServerManagedFieldsFromRequestBody() throws Exception
    {
        when(commentService.insertComment(any(Comment.class))).thenReturn(1);
        String body = "{\"articleId\":1,\"nickname\":\"访客\",\"content\":\"内容\","
            + "\"status\":\"1\",\"delFlag\":2,\"createBy\":\"attacker\",\"updateBy\":\"attacker\","
            + "\"userId\":1,\"createTime\":\"2000-01-01 00:00:00\"}";

        mockMvc.perform(post("/api/comment")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200));

        ArgumentCaptor<Comment> captor = ArgumentCaptor.forClass(Comment.class);
        verify(commentService).insertComment(captor.capture());
        Comment saved = captor.getValue();
        assertNull(saved.getUserId(), "userId 不在 DTO 白名单内");
        assertNull(saved.getUpdateBy(), "updateBy 不在 DTO 白名单内");
        assertEquals("0", saved.getStatus(), "审核状态由服务端按 comment_review 决定，不能被请求体指定为已发布");
    }

    /**
     * 前台详情不得泄露内部字段。
     *
     * <p>匿名响应曾包含 {@code contentMd}（编辑器原稿，可能与已渲染正文不同）、
     * {@code authorId}/{@code authorName}（后台账号身份）、{@code delFlag} 与审计列。
     * 这里同时断言公开字段仍在，防止将来「整个字段表一起清空」式误修。</p>
     */
    @Test
    void articleDetailShouldHideInternalFields() throws Exception
    {
        Article article = publishedArticle(7L);
        article.setContent("<p>已渲染正文</p>");
        article.setContentMd("# 编辑器原稿");
        article.setAuthorId(9L);
        article.setAuthorName("内部运营账号");
        article.setCreateBy("admin");
        article.setRemark("内部备注");
        article.setTagIds(java.util.List.of(3L));
        when(articleService.selectArticleById(7L)).thenReturn(article);
        when(settingService.selectSettingValueByKey("view_count_enabled")).thenReturn("false");

        mockMvc.perform(get("/api/article/7"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200))
            .andExpect(jsonPath("$.data.article.content").value("<p>已渲染正文</p>"))
            .andExpect(jsonPath("$.data.article.contentMd").doesNotExist())
            .andExpect(jsonPath("$.data.article.authorId").doesNotExist())
            .andExpect(jsonPath("$.data.article.authorName").doesNotExist())
            .andExpect(jsonPath("$.data.article.remark").doesNotExist())
            .andExpect(jsonPath("$.data.article.tagIds").doesNotExist());
    }

    /** 非法/伪造 path 不得写入统计明细，回退为文章规范路径 */
    @Test
    void articleDetailShouldFallbackForInvalidPagePath() throws Exception
    {
        when(articleService.selectArticleById(7L)).thenReturn(publishedArticle(7L));
        when(settingService.selectSettingValueByKey("view_count_enabled")).thenReturn("true");

        mockMvc.perform(get("/api/article/7").param("pagePath", "/admin/system/user"))
            .andExpect(status().isOk());

        verify(visitLogService).recordVisit(eq("article"), eq(7L), eq("/article/7"), anyString(), any());
    }

    /** 旧的独立计数接口同样接受 pagePath（公开 API，仍可能有外部调用方） */
    @Test
    void articleViewEndpointShouldRecordActualPagePath() throws Exception
    {
        when(settingService.selectSettingValueByKey("view_count_enabled")).thenReturn("true");

        mockMvc.perform(post("/api/article/view/7").param("pagePath", "/business/7"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200));

        verify(visitLogService).recordVisit(eq("article"), eq(7L), eq("/business/7"), anyString(), any());
    }

    private Article publishedArticle(Long id)
    {
        Article article = new Article();
        article.setId(id);
        article.setTitle("已发布内容");
        article.setStatus(1L);
        article.setDelFlag(0L);
        return article;
    }

    private static Article rssArticle(Long id, String title, String articleType, String slug)
    {
        Article article = new Article();
        article.setId(id);
        article.setTitle(title);
        article.setArticleType(articleType);
        article.setSlug(slug);
        return article;
    }

    /**
     * 文章详情端点必须进入 @Anonymous 扫描出的匿名放行清单。
     *
     * <p>事故回归：@Anonymous 曾夹在两段 Javadoc 之间、挂到了私有方法 resolvePublishedArticle 上，
     * 真正的端点 getArticleDetail 没有注解。SecurityConfig 只放行扫描清单里的 URL，
     * 加上前端公开接口不带头（isToken:false），所有访客访问 /api/article/{id} 一律 401。
     * 本测试跑的就是生产同款 PermitAllUrlProperties 扫描，注解一旦挂错位置立即红灯。</p>
     */
    @Test
    void articleDetailShouldBeRegisteredAsAnonymousPermitUrl()
    {
        try (AnnotationConfigWebApplicationContext ctx = new AnnotationConfigWebApplicationContext())
        {
            ctx.refresh();
            // 手动注册的实例不经过后置处理器：本测试只关心请求映射与 @Anonymous 扫描，无需注入依赖
            ctx.getBeanFactory().registerSingleton("frontController", new FrontController());

            RequestMappingHandlerMapping mapping = new RequestMappingHandlerMapping();
            mapping.setApplicationContext(ctx);
            mapping.afterPropertiesSet();
            ctx.getBeanFactory().registerSingleton("requestMappingHandlerMapping", mapping);

            PermitAllUrlProperties permitAllUrl = new PermitAllUrlProperties();
            permitAllUrl.setApplicationContext(ctx);
            permitAllUrl.afterPropertiesSet();

            assertTrue(permitAllUrl.getUrls().contains("/api/article/{key:[A-Za-z0-9_-]+}"),
                "@Anonymous 缺失或挂错位置：/api/article/{key} 未进入匿名放行清单，前台访客会被拦截成 401");
        }
    }
}
