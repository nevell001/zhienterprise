package com.zhi.web.controller.site;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.Map;
import java.util.HashMap;
import java.io.IOException;
import java.io.PrintWriter;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.regex.Pattern;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.zhi.common.annotation.Anonymous;
import com.zhi.common.annotation.RepeatSubmit;
import com.zhi.common.utils.SiteSwitchUtils;
import com.zhi.common.utils.SecurityUtils;
import com.zhi.common.utils.ip.IpUtils;
import com.zhi.common.annotation.RateLimiter;
import com.zhi.common.enums.LimitType;
import com.zhi.common.core.controller.BaseController;
import com.zhi.common.core.domain.AjaxResult;
import com.zhi.common.core.page.TableDataInfo;
import com.zhi.system.domain.Article;
import com.zhi.system.domain.Category;
import com.zhi.system.domain.Comment;
import com.zhi.web.controller.site.vo.FrontCommentVo;
import com.zhi.system.domain.Setting;
import com.zhi.system.domain.Tag;
import com.zhi.system.service.IArticleService;
import com.zhi.system.service.ICategoryService;
import com.zhi.system.service.ICommentService;
import com.zhi.system.service.ISettingService;
import com.zhi.system.service.IStatsOverviewService;
import com.zhi.system.service.ITagService;
import com.zhi.system.service.IVisitLogService;
import com.zhi.system.service.ISysConfigService;
import com.zhi.system.domain.SysConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import com.zhi.common.core.domain.model.LoginUser;
import com.github.pagehelper.PageInfo;

/**
 * 上下篇文章信息DTO
 */
class ArticleNavigationDTO {
    private Long id;
    private String title;
    
    public ArticleNavigationDTO() {}
    
    public ArticleNavigationDTO(Long id, String title) {
        this.id = id;
        this.title = title;
    }
    
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
}

/**
 * 站点前台控制器
 * 
 * @author nevell
 * @date 2025-10-11
 */
@RestController
@RequestMapping("/api")
public class FrontController extends BaseController
{
    private static final Logger log = LoggerFactory.getLogger(FrontController.class);

    public FrontController() {
        log.debug("FrontController initialized");
    }

    @Autowired
    private IArticleService articleService;

    @Autowired
    private ICategoryService categoryService;

    @Autowired
    private ICommentService commentService;

    @Autowired
    private ISettingService settingService;

    @Autowired
    private IVisitLogService visitLogService;

    @Autowired
    private ITagService tagService;

    @Autowired
    private IStatsOverviewService statsOverviewService;

    @Autowired
    private ISysConfigService sysConfigService;

    /**
     * 获取前台公开展示的统计概览（匿名可访问）
     *
     * <p>只返回站点内容维度的公开计数（已发布文章/分类/标签/已通过评论/总浏览量），
     * 不包含注册用户数、系统运行状态等后台敏感信息；口径与后台概览共用
     * {@link IStatsOverviewService}，避免两处数字各说各话。
     * 后台完整统计请使用 {@code /statistics/overview}（需要 statistics:overview:list 权限）。</p>
     */
    @Anonymous
    @GetMapping("/stats/overview")
    public AjaxResult getPublicStatsOverview()
    {
        return success(statsOverviewService.publicOverview());
    }

    /**
     * 按数字 ID 或 slug 解析文章；slug 只命中已发布且未删除的文章，数字 ID 由后续状态校验兜底
     */
    private Article resolvePublishedArticle(String key) {
        if (key == null || key.isEmpty()) {
            return null;
        }
        if (key.chars().allMatch(Character::isDigit)) {
            try {
                return articleService.selectArticleById(Long.parseLong(key));
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return articleService.selectArticleBySlug(key);
    }

    /** 访问明细允许记录的页面路径：详情接口被文章/核心业务/解决方案三个入口共用 */
    private static final Pattern VISIT_PATH_PATTERN =
        Pattern.compile("^/(article|business|solutions)/[A-Za-z0-9_-]{1,100}$");

    /**
     * 访问路径以调用方传入的实际页面为准（业务/方案详情复用同一详情接口）；
     * 非法或缺失值回退为文章规范路径，避免任意字符串落进统计明细
     */
    private String resolveVisitPath(String pagePath, Long id) {
        return pagePath != null && VISIT_PATH_PATTERN.matcher(pagePath).matches()
            ? pagePath
            : "/article/" + id;
    }

    /**
     * 获取文章详情（前台用）
     */
    @Anonymous
    @GetMapping("/article/{key:[A-Za-z0-9_-]+}")
    public AjaxResult getArticleDetail(@PathVariable("key") String key,
        @RequestParam(value = "pagePath", required = false) String pagePath,
        HttpServletRequest request)
    {
        logger.info("请求文章详情，key: {}", key);

        // 兼容两种入口：数字 ID（历史链接）与 slug 伪静态链接，先解析再计数
        Article article = resolvePublishedArticle(key);
        if (article == null) {
            logger.warn("文章不存在或未发布，key: {}", key);
            return error("文章不存在");
        }
        Long id = article.getId();

        logger.info("找到文章，ID: {}, 状态: {}, 删除标记: {}, 浏览量: {}",
            id, article.getStatus(), article.getDelFlag(), article.getViewCount());
        
        // 确保所有字段都有值，避免null
        if (article.getStatus() == null) {
            article.setStatus(0L); // 默认草稿状态
        }
        // 使用安全的null检查方式
        Long status = article.getStatus();
        if (status == null) {
            logger.warn("文章状态为空，ID: {}", id);
            return error("文章状态无效");
        }

        if (!Long.valueOf(1L).equals(status)) {
            logger.warn("文章未发布，ID: {}, 状态: {}", id, status);
            return error("文章未发布");
        }

        // 使用安全的null检查方式，避免直接调用getDelFlag().longValue()
        Long delFlag = article.getDelFlag();
        if (delFlag == null) {
            logger.warn("文章删除标记为空，ID: {}, 设置为默认值0", id);
            article.setDelFlag(0L); // 使用默认值
            delFlag = 0L;
        }
        // 然后安全地检查delFlag的值
        if (!Long.valueOf(0L).equals(delFlag)) {
            logger.warn("文章已删除，ID: {}, 删除标记: {}", id, delFlag);
            return error("文章已删除");
        }

        logger.info("文章状态检查通过，ID: {}", id);

        // 检查浏览统计开关，决定是否增加浏览量
        try {
            String viewCountEnabled = settingService.selectSettingValueByKey("view_count_enabled");

            // 如果浏览统计开关为 true 或 "true"，或者未设置（默认启用），则增加浏览量
            boolean shouldCount = SiteSwitchUtils.isOn(viewCountEnabled);

            if (shouldCount) {
                String viewerKey = buildViewerKey(request);
                articleService.addViewCount(id, viewerKey);
                // 文章访问同样写入 zhi_visit_log 明细，否则管理端文章 PV/UV 明细永远为空
                visitLogService.recordVisit("article", id, resolveVisitPath(pagePath, id), viewerKey, request);
                logger.info("文章浏览量已增加，ID: {}", id);
            } else {
                logger.info("浏览统计已禁用，跳过增加浏览量，ID: {}", id);
            }
        } catch (Exception e) {
            logger.error("浏览量统计失败，ID: {}, 错误: {}", id, e.getMessage());
            // 即使增加浏览量失败，也继续返回文章详情
        }

        // 确保所有必要字段都有默认值，防止前端显示问题
        if (article.getViewCount() == null) article.setViewCount(0L);
        if (article.getLikeCount() == null) article.setLikeCount(0L);
        if (article.getCommentCount() == null) article.setCommentCount(0L);
        if (article.getIsTop() == null) article.setIsTop(0L);
        if (article.getIsRecommend() == null) article.setIsRecommend(0L);
        if (article.getTitle() == null) article.setTitle("无标题文章");
        if (article.getContent() == null) article.setContent("暂无内容");
        if (article.getSummary() == null) article.setSummary("");
        if (article.getAuthor() == null) article.setAuthor("未知作者");
        if (article.getAuthorName() == null) article.setAuthorName(article.getAuthor());
        
        // 获取上一篇和下一篇文章，使用专门的DTO对象
        Map<String, Object> extraInfo = new HashMap<>();
        
        try {
            Article prevArticle = articleService.getPrevArticle(id);
            Article nextArticle = articleService.getNextArticle(id);
            
            // 使用DTO对象避免序列化问题，添加更严格的null检查
            if (prevArticle != null && prevArticle.getId() != null && prevArticle.getStatus() != null && prevArticle.getStatus().equals(1L)) {
                ArticleNavigationDTO prevArticleDTO = new ArticleNavigationDTO(
                    prevArticle.getId(), 
                    prevArticle.getTitle() != null ? prevArticle.getTitle() : "上一篇"
                );
                extraInfo.put("prevArticle", prevArticleDTO);
            } else {
                extraInfo.put("prevArticle", null);
            }
            
            if (nextArticle != null && nextArticle.getId() != null && nextArticle.getStatus() != null && nextArticle.getStatus().equals(1L)) {
                ArticleNavigationDTO nextArticleDTO = new ArticleNavigationDTO(
                    nextArticle.getId(), 
                    nextArticle.getTitle() != null ? nextArticle.getTitle() : "下一篇"
                );
                extraInfo.put("nextArticle", nextArticleDTO);
            } else {
                extraInfo.put("nextArticle", null);
            }
        } catch (Exception e) {
            // 处理获取上下篇文章时的异常，确保即使出错也能返回文章详情
            extraInfo.put("prevArticle", null);
            extraInfo.put("nextArticle", null);
            log.warn("获取上下篇文章出错: {}", e.getMessage());
        }

        // 添加分类信息
        try {
            if (article.getCategoryId() != null) {
                Category category = categoryService.selectCategoryById(article.getCategoryId());
                if (category != null && "0".equals(category.getDelFlag())) {
                    extraInfo.put("category", category);
                }
            }
        } catch (Exception e) {
            log.warn("获取分类信息出错: {}", e.getMessage());
        }

        // 构建返回数据结构，包含文章主体和额外信息（上下篇文章、分类信息等）
        Map<String, Object> result = new HashMap<>();
        stripInternalFields(article);
        result.put("article", article);
        result.put("extraInfo", extraInfo);
        return success(result);
    }

    /**
     * 获取文章列表（前台用，支持分页）
     */
    @Anonymous
    @GetMapping("/article/list")
    public TableDataInfo articleList(Article article)
    {
        // 设置查询条件
        article.setStatus(1L); // 只查询已发布的文章
        article.setDelFlag(0L); // 只查询未删除的文章

        startPage(); // 启用分页
        List<Article> list = articleService.selectArticleList(article);
        return getDataTable(stripInternalFields(list));
    }

    /**
     * 搜索文章（前台用，支持分页）
     */
    @Anonymous
    @RateLimiter(key = "zhi:search:", time = 60, count = 30, limitType = LimitType.IP)
    @GetMapping("/article/search")
    public TableDataInfo searchArticles(Article article, @RequestParam(value = "keyword", required = false) String keyword)
    {
        // 搜索功能开关：关闭后返回明确提示，避免只隐藏前端入口
        String searchEnabled = settingService.selectSettingValueByKey("search_enabled");
        if (SiteSwitchUtils.isOff(searchEnabled))
        {
            TableDataInfo disabled = new TableDataInfo();
            disabled.setCode(500);
            disabled.setMsg("搜索功能已关闭");
            disabled.setRows(new java.util.ArrayList<>());
            disabled.setTotal(0);
            return disabled;
        }

        // 设置查询条件
        article.setStatus(1L); // 只查询已发布的文章
        article.setDelFlag(0L); // 只查询未删除的文章
        
        startPage(); // 启用分页
        
        List<Article> list;
        if (keyword != null && !keyword.trim().isEmpty()) {
            // 如果有搜索关键词，则进行模糊搜索
            list = articleService.searchArticles(keyword, article);
        } else {
            // 否则按常规条件查询
            list = articleService.selectArticleList(article);
        }
        
        return getDataTable(stripInternalFields(list));
    }

    /**
     * 根据分类获取文章列表（前台用，支持分页；路由参数兼容数字 ID 与 alias）
     */
    @Anonymous
    @GetMapping("/article/category/{key:[A-Za-z0-9_-]+}")
    public TableDataInfo getArticlesByCategory(@PathVariable("key") String key, Article article)
    {
        // 兼容数字 ID（历史链接）与 alias 伪静态链接
        Category category = resolveFrontCategory(key);
        if (category == null) {
            TableDataInfo empty = new TableDataInfo();
            empty.setCode(200);
            empty.setRows(new java.util.ArrayList<>());
            empty.setTotal(0);
            return empty;
        }

        // 设置查询条件
        article.setCategoryId(category.getId());
        article.setStatus(1L); // 只查询已发布的文章
        article.setDelFlag(0L); // 只查询未删除的文章

        startPage(); // 启用分页
        List<Article> list = articleService.selectArticleList(article);
        return getDataTable(stripInternalFields(list));
    }

    /**
     * 根据标签获取文章列表（前台用，支持分页）
     */
    @Anonymous
    @GetMapping("/article/tag/{tagId}")
    public TableDataInfo getArticlesByTag(@PathVariable("tagId") Long tagId, Article article)
    {
        startPage(); // 启用分页
        List<Article> list = articleService.selectArticlesByTagId(tagId);
        return getDataTable(stripInternalFields(list));
    }

    /**
     * 获取热门文章（前台用，支持分页）
     */
    @Anonymous
    @GetMapping("/article/hot")
    public TableDataInfo getHotArticles(Article article)
    {
        // 设置查询条件
        article.setStatus(1L); // 只查询已发布的文章
        article.setDelFlag(0L); // 只查询未删除的文章

        startPage(); // 启用分页
        List<Article> list = articleService.selectHotArticles(article);
        return getDataTable(stripInternalFields(list));
    }

    /**
     * 更新文章浏览量（前台用）
     */
    @Anonymous
    @RateLimiter(key = "zhi:view:", time = 60, count = 10, limitType = LimitType.IP)
    @PostMapping("/article/view/{id}")
    public AjaxResult addArticleView(@PathVariable("id") Long id,
        @RequestParam(value = "pagePath", required = false) String pagePath,
        HttpServletRequest request)
    {
        // 检查浏览统计开关
        String viewCountEnabled = settingService.selectSettingValueByKey("view_count_enabled");

        // 浏览统计开关：未配置或开启都算启用（与全站开关判定同口径）
        boolean shouldCount = SiteSwitchUtils.isOn(viewCountEnabled);

        if (shouldCount) {
            String viewerKey = buildViewerKey(request);
            articleService.addViewCount(id, viewerKey);
            visitLogService.recordVisit("article", id, resolveVisitPath(pagePath, id), viewerKey, request);
            logger.info("文章浏览量已增加（API调用），ID: {}", id);
        } else {
            logger.info("浏览统计已禁用，跳过增加浏览量，ID: {}", id);
        }

        return success();
    }

    /**
     * 获取相关文章（前台用）
     */
    @Anonymous
    @GetMapping("/article/related/{id}")
    public AjaxResult getRelatedArticles(@PathVariable("id") Long id)
    {
        List<Article> relatedArticles = articleService.selectRelatedArticles(id);
        return success(stripInternalFields(relatedArticles));
    }

    /**
     * 获取文章评论列表（前台用）
     * 顶级评论分页，回复按所属楼层挂在各自 replies 里；两级都只取已发布（status=1）
     */
    @Anonymous
    @GetMapping("/comment/article/{articleId}")
    public TableDataInfo getArticleComments(@PathVariable("articleId") Long articleId,
                                            @RequestParam(value = "sort", required = false, defaultValue = "newest") String sort)
    {
        // 功能开关：关闭后连读取一起拒绝，避免只隐藏前端入口（与留言板同一口径）
        String commentEnabled = settingService.selectSettingValueByKey("comment_enabled");
        if (SiteSwitchUtils.isOff(commentEnabled))
        {
            TableDataInfo disabled = new TableDataInfo();
            disabled.setCode(500);
            disabled.setMsg("评论功能已关闭");
            disabled.setRows(new ArrayList<>());
            disabled.setTotal(0);
            return disabled;
        }

        String normalizedSort = "oldest".equals(sort) ? "oldest" : "newest";

        Comment topQuery = new Comment();
        topQuery.setArticleId(articleId);
        topQuery.setStatus("1");
        topQuery.getParams().put("topLevelOnly", Boolean.TRUE);
        topQuery.getParams().put("sort", normalizedSort);

        startPage(); // 分页只作用于顶级评论
        // 前台专用查询 + 显式投影：既不从库里取、也不在响应里输出 email 等 PII
        List<Comment> topComments = commentService.selectFrontCommentList(topQuery);
        long total = new PageInfo<>(topComments).getTotal();

        List<FrontCommentVo> rows = topComments.stream().map(FrontCommentVo::from).collect(Collectors.toList());
        attachReplies(articleId, rows);

        // getDataTable 会按 rows 重新推算 total，这里恢复为顶级评论总数（分页依据）
        TableDataInfo tableData = getDataTable(rows);
        tableData.setTotal(total);
        return tableData;
    }

    /**
     * 取回文章的全部回复，按所属楼层（顶级评论）挂到当前页的 rows 上。
     * 回复列表固定按时间正序，保持对话先后；不属于当前页楼层的回复直接跳过。
     */
    private void attachReplies(Long articleId, List<FrontCommentVo> rows)
    {
        if (rows.isEmpty())
        {
            return;
        }
        Comment replyQuery = new Comment();
        replyQuery.setArticleId(articleId);
        replyQuery.setStatus("1");
        replyQuery.getParams().put("repliesOnly", Boolean.TRUE);
        replyQuery.getParams().put("sort", "oldest");
        List<Comment> replies = commentService.selectFrontCommentList(replyQuery);
        if (replies.isEmpty())
        {
            return;
        }

        Map<Long, FrontCommentVo> rowById = new HashMap<>();
        for (FrontCommentVo row : rows)
        {
            rowById.put(row.getId(), row);
        }
        Map<Long, Long> parentByReplyId = new HashMap<>();
        for (Comment reply : replies)
        {
            // 顶级评论 parent_id 落库是 0（默认值），回复判定统一按 > 0
            if (reply.getParentId() != null && reply.getParentId() > 0)
            {
                parentByReplyId.put(reply.getId(), reply.getParentId());
            }
        }

        for (Comment reply : replies)
        {
            Long rootId = resolveThreadRoot(reply.getParentId(), rowById, parentByReplyId);
            FrontCommentVo root = rootId == null ? null : rowById.get(rootId);
            if (root != null)
            {
                root.getReplies().add(FrontCommentVo.from(reply));
            }
        }
    }

    /**
     * 沿 parentId 向上找回复所属的楼层；父级不在当前页或链路异常时返回 null。
     * 深度上限用于兜底脏数据里的父子环，避免匿名接口死循环。
     */
    private static Long resolveThreadRoot(Long parentId, Map<Long, FrontCommentVo> rowById, Map<Long, Long> parentByReplyId)
    {
        Long cursor = parentId;
        for (int depth = 0; cursor != null && depth < 64; depth++)
        {
            if (rowById.containsKey(cursor))
            {
                return cursor;
            }
            if (!parentByReplyId.containsKey(cursor))
            {
                return null;
            }
            cursor = parentByReplyId.get(cursor);
        }
        return null;
    }

    /**
     * 当前文章已发布评论数（含回复），随评论增删改回传，前台计数无需猜测审核结果
     */
    private Map<String, Object> commentCountData(Long articleId)
    {
        Comment countQuery = new Comment();
        countQuery.setArticleId(articleId);
        countQuery.setStatus("1");
        Map<String, Object> data = new HashMap<>();
        data.put("commentCount", commentService.selectCommentCount(countQuery));
        return data;
    }

    /**
     * 添加评论（前台用）
     */
    @Anonymous
    @RateLimiter(key = "zhi:comment:", time = 60, count = 10, limitType = LimitType.IP)
    @RepeatSubmit
    @PostMapping("/comment")
    public AjaxResult addComment(@RequestBody com.zhi.web.controller.site.dto.CommentCreateBody body)
    {
        // 请求体是字段白名单 DTO，不再直接绑定持久化实体：客户端即使提交 userId/status/delFlag
        // /createTime/updateBy 等字段也会被 Jackson 直接忽略，而不是靠控制器事后覆盖。
        Comment comment = new Comment();
        comment.setArticleId(body.getArticleId());
        comment.setParentId(body.getParentId());
        comment.setNickname(body.getNickname());
        comment.setEmail(body.getEmail());
        comment.setContent(body.getContent());

        // 评论功能开关：关闭后直接拒绝，避免只隐藏前端入口仍可被脚本提交
        String commentEnabled = settingService.selectSettingValueByKey("comment_enabled");
        if (SiteSwitchUtils.isOff(commentEnabled))
        {
            return error("评论功能已关闭");
        }

        // 先按登录账号补全归属与昵称，再校验：登录态的评论表单不采集昵称，
        // 校验放在补全之前会把登录用户的评论一律拒成"昵称不能为空"。
        //
        // 归属只认服务端会话，客户端传来的 userId 一律覆盖（与 FrontMessageController 同口径）：
        // 旧写法只在 userId 为空时补，匿名请求带个 userId 就能把评论挂到任意账号名下 ——
        // 前台列表按 user_id 关联 sys_user 取头像/昵称，等于让垃圾评论顶着真实客户身份出现；
        // 且 updateMyComment/deleteMyComment 也以该字段判归属，被冒充的账号还能改删这条内容。
        // create_time 同样归服务端：伪造时间会打乱楼层排序与审核判断。
        boolean authenticated = false;
        try {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof LoginUser loginUser) {
                authenticated = true;
                comment.setUserId(loginUser.getUserId());
                if (comment.getNickname() == null || comment.getNickname().isEmpty()) {
                    comment.setNickname(loginUser.getUser().getNickName());
                }
            }
        } catch (Exception ignored) {
            // 匿名用户，无需填充
        }
        if (!authenticated)
        {
            comment.setUserId(null);
        }
        comment.setCreateTime(null);

        // 服务端校验，防止绕过前端限制
        String nickname = comment.getNickname();
        String content = comment.getContent();
        if (comment.getArticleId() == null)
        {
            return error("文章ID不能为空");
        }
        if (nickname == null || nickname.trim().isEmpty())
        {
            return error("昵称不能为空");
        }
        if (nickname.trim().length() > 50)
        {
            return error("昵称长度不能超过50个字符");
        }
        if (content == null || content.trim().isEmpty())
        {
            return error("评论内容不能为空");
        }
        if (content.length() > 500)
        {
            return error("评论内容长度不能超过500个字符");
        }
        if (comment.getEmail() != null && comment.getEmail().length() > 100)
        {
            return error("邮箱长度不能超过100个字符");
        }

        // 回复必须挂在同一篇文章的既有评论下，避免任意 parentId 串文章/凭空造楼层
        if (comment.getParentId() != null)
        {
            Comment parentComment = commentService.selectCommentById(comment.getParentId());
            if (parentComment == null || !comment.getArticleId().equals(parentComment.getArticleId()))
            {
                return error("回复的评论不存在或不属于当前文章");
            }
        }

        // 检查评论审核开关，根据站点设置决定是否需要审核
        String commentReviewSetting = settingService.selectSettingValueByKey("comment_review");

        // 如果评论审核开关为 true 或 "true"，则设置为待审核（0）；否则直接发布（1）
        // 默认需要审核（安全考虑）
        boolean needsReview = SiteSwitchUtils.isOn(commentReviewSetting);

        comment.setStatus(needsReview ? "0" : "1");

        logger.info("新评论提交: articleId={}, status={} (审核开关={})",
                    comment.getArticleId(),
                    needsReview ? "待审核" : "已发布",
                    commentReviewSetting);

        int rows = commentService.insertComment(comment);
        if (rows <= 0)
        {
            return error("评论发表失败");
        }
        return success(commentCountData(comment.getArticleId()));
    }

    /**
     * 修改本人评论（需登录 + 归属校验）
     */
    @RateLimiter(key = "zhi:comment:update:", time = 60, count = 10, limitType = LimitType.IP)
    @PutMapping("/comment/{id}")
    public AjaxResult updateMyComment(@PathVariable("id") Long id, @RequestBody com.zhi.web.controller.site.dto.CommentUpdateBody payload)
    {
        Long userId = SecurityUtils.getUserId();
        if (userId == null)
        {
            return error("请先登录");
        }
        Comment existing = commentService.selectCommentById(id);
        if (existing == null || !userId.equals(existing.getUserId()))
        {
            return error("评论不存在或无权修改");
        }

        String content = payload == null ? null : payload.getContent();
        if (content == null || content.trim().isEmpty())
        {
            return error("评论内容不能为空");
        }
        if (content.length() > 500)
        {
            return error("评论内容长度不能超过500个字符");
        }

        Comment update = new Comment();
        update.setId(id);
        update.setContent(content);
        update.setUpdateBy(SecurityUtils.getUsername());
        update.setUpdateTime(new java.util.Date());
        // 编辑后若开启评论审核则回退为待审核，避免发布后绕过审核改写内容
        if (SiteSwitchUtils.isOn(settingService.selectSettingValueByKey("comment_review")))
        {
            update.setStatus("0");
        }
        int rows = commentService.updateComment(update);
        if (rows <= 0)
        {
            return error("评论修改失败");
        }
        return success(commentCountData(existing.getArticleId()));
    }

    /**
     * 删除本人评论（需登录 + 归属校验）
     */
    @RateLimiter(key = "zhi:comment:delete:", time = 60, count = 10, limitType = LimitType.IP)
    @DeleteMapping("/comment/{id}")
    public AjaxResult deleteMyComment(@PathVariable("id") Long id)
    {
        Long userId = SecurityUtils.getUserId();
        if (userId == null)
        {
            return error("请先登录");
        }
        Comment existing = commentService.selectCommentById(id);
        if (existing == null || !userId.equals(existing.getUserId()))
        {
            return error("评论不存在或无权删除");
        }
        int rows = commentService.deleteCommentById(id);
        if (rows <= 0)
        {
            return error("评论删除失败");
        }
        return success(commentCountData(existing.getArticleId()));
    }

    /**
     * 获取分类列表（前台用，包含文章数量）
     */
    @Anonymous
    @GetMapping("/category/list")
    public AjaxResult categoryList()
    {
        Category category = new Category();
        category.setDelFlag("0"); // 只查询未删除的分类
        category.setStatus(1); // 只查询启用的分类（1=启用，0=禁用）
        List<Category> list = categoryService.selectCategoryListForFront(category);
        return success(list);
    }

    /**
     * 按数字 ID 或 alias 解析前台分类；alias 只命中启用且未删除的分类
     */
    private Category resolveFrontCategory(String key) {
        if (key == null || key.isEmpty()) {
            return null;
        }
        if (key.chars().allMatch(Character::isDigit)) {
            try {
                Category category = categoryService.selectCategoryById(Long.parseLong(key));
                // 数字 ID 路径保留旧接口的删除校验（status 不限，与历史行为一致）
                if (category == null) {
                    return null;
                }
                String delFlag = category.getDelFlag();
                if (delFlag != null && !"0".equals(delFlag)) {
                    return null;
                }
                return category;
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return categoryService.selectCategoryByAlias(key);
    }

    /**
     * 获取分类详情（前台用）
     */
    @Anonymous
    @GetMapping("/category/{id}")
    public AjaxResult getCategory(@PathVariable(value = "id", required = false) String idStr)
    {
        if (idStr == null || "undefined".equals(idStr) || idStr.trim().isEmpty()) {
            return error("分类ID不能为空");
        }

        // 兼容数字 ID（历史链接）与 alias 伪静态链接
        Category category = resolveFrontCategory(idStr.trim());
        if (category == null) {
            return error("分类不存在或已删除");
        }
        return success(category);
    }

    /**
     * 获取标签列表（前台用）
     */
    @Anonymous
    @GetMapping("/tag/list")
    public AjaxResult tagList()
    {
        Tag tag = new Tag();
        tag.setDelFlag(0); // 只查询未删除的标签
        List<Tag> list = tagService.selectTagList(tag);
        return success(list);
    }

    /**
     * 获取标签详情（前台用）
     */
    @Anonymous
    @GetMapping("/tag/{id}")
    public AjaxResult getTag(@PathVariable("id") Long id)
    {
        Tag tag = tagService.selectTagById(id);
        if (tag == null)
        {
            return error("标签不存在");
        }
        // 检查删除标记，避免泄露已删除的标签
        Integer delFlag = tag.getDelFlag();
        if (delFlag != null && !Integer.valueOf(0).equals(delFlag))
        {
            return error("标签不存在");
        }
        return success(tag);
    }

    /**
     * 获取标签云（包含文章数量）
     */
    @Anonymous
    @GetMapping("/tag/cloud")
    public AjaxResult getTagCloud()
    {
        log.debug("getTagCloud method called");
        List<Map<String, Object>> tagCloud = tagService.getTagCloud();
        log.debug("tagCloud size: {}", tagCloud != null ? tagCloud.size() : "null");
        return success(tagCloud);
    }

    /**
     * 获取RSS订阅
     */
    @Anonymous
    @GetMapping(value = "/rss", produces = "application/xml;charset=UTF-8")
    public void getRssFeed(HttpServletResponse response) throws IOException {
        response.setContentType("application/xml;charset=UTF-8");
        PrintWriter out = response.getWriter();

        // 从配置中读取站点URL，如果配置不存在则使用默认值
        String siteUrl = settingService.selectSettingValueByKey("blog_url");
        if (siteUrl == null || siteUrl.trim().isEmpty()) {
            siteUrl = "http://localhost:3000";
        }

        // 从配置中读取站点标题与描述，避免硬编码
        String siteName = settingService.selectSettingValueByKey("blog_name");
        if (siteName == null || siteName.trim().isEmpty()) {
            siteName = "知企建站系统";
        }
        String siteDesc = settingService.selectSettingValueByKey("blog_desc");
        if (siteDesc == null || siteDesc.trim().isEmpty()) {
            siteDesc = "欢迎来到我的站点";
        }
        siteUrl = normalizeBaseUrl(siteUrl);

        DateTimeFormatter rfc1123 = DateTimeFormatter.ofPattern("EEE, dd MMM yyyy HH:mm:ss Z", Locale.ENGLISH);

        out.println("<?xml version=\"1.0\" encoding=\"UTF-8\"?>");
        out.println("<rss version=\"2.0\">");
        out.println("<channel>");
        out.println("<title>" + cdata(siteName) + "</title>");
        out.println("<link>" + escapeXml(siteUrl) + "</link>");
        out.println("<description>" + cdata(siteDesc) + "</description>");
        out.println("<language>zh-CN</language>");

        // 获取最新的10篇文章
        Article article = new Article();
        article.setStatus(1L);
        article.setDelFlag(0L);

        // 只取最新 10 篇：之前是把全部已发布文章（含 longtext 正文）拉进内存再截断
        com.github.pagehelper.PageHelper.startPage(1, 10, false);
        List<Article> articles = articleService.selectArticleList(article);
        com.github.pagehelper.PageHelper.clearPage();
        int count = 0;
        for (Article item : articles) {
            if (count >= 10) break;

            String pubDate = "";
            if (item.getCreateTime() != null) {
                pubDate = item.getCreateTime().toInstant().atZone(ZoneId.systemDefault())
                    .format(rfc1123);
            }

            out.println("<item>");
            out.println("<title>" + cdata(item.getTitle()) + "</title>");
            String itemUrl = siteUrl + rssArticlePath(item);
            out.println("<link>" + escapeXml(itemUrl) + "</link>");
            out.println("<description>" + cdata(item.getSummary()) + "</description>");
            out.println("<pubDate>" + pubDate + "</pubDate>");
            out.println("<guid isPermaLink=\"true\">" + escapeXml(itemUrl) + "</guid>");
            out.println("</item>");

            count++;
        }

        out.println("</channel>");
        out.println("</rss>");
        out.flush();
    }

    /** RSS 条目按内容类型使用与 sitemap 一致的规范入口，优先 slug。 */
    private static String rssArticlePath(Article article)
    {
        String type = article.getArticleType();
        String slug = article.getSlug();
        String segment = slug != null && !slug.trim().isEmpty()
            ? slug.trim() : String.valueOf(article.getId());
        if ("solution".equals(type))
        {
            return "/solutions/" + segment;
        }
        if ("business".equals(type) || "case".equals(type))
        {
            return "/business/" + segment;
        }
        return "/article/" + segment;
    }

    private static String normalizeBaseUrl(String url)
    {
        String value = url == null ? "" : url.trim();
        while (value.endsWith("/"))
        {
            value = value.substring(0, value.length() - 1);
        }
        return value;
    }

    private static String cdata(String value)
    {
        String text = value == null ? "" : value;
        return "<![CDATA[" + text.replace("]]>", "]]]]><![CDATA[>") + "]]>";
    }

    private static String escapeXml(String value)
    {
        if (value == null)
        {
            return "";
        }
        return value.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;");
    }

    /**
     * 生成访问者去重标识：优先登录用户ID，否则取客户端IP
     *
     * @param request 当前请求
     * @return 去重标识；获取失败返回 null（此时不去重）
     */
    private String buildViewerKey(HttpServletRequest request)
    {
        try
        {
            Long userId = SecurityUtils.getUserId();
            if (userId != null)
            {
                return "u" + userId;
            }
        }
        catch (Exception ignored)
        {
            // 未登录，回退到 IP
        }
        try
        {
            String ip = IpUtils.getIpAddr(request);
            if (ip == null || ip.isEmpty())
            {
                return null;
            }
            return "ip:" + ip;
        }
        catch (Exception ignored)
        {
            return null;
        }
    }

    /**
     * 清除只供后台使用的字段，再交给公开响应序列化。
     *
     * <p>前台列表/详情直接返回持久化实体，曾把 {@code contentMd}（Markdown 编辑器原稿，可能与
     * 已渲染正文不同）、{@code authorId}/{@code authorName}（后台账号身份）、{@code delFlag}
     * 与 {@code createBy/updateBy/remark} 等内部审计列暴露给匿名访问者。
     * 不能靠 {@code @JsonView} 解决：响应外层是 AjaxResult 包装对象，激活视图会把未标注的
     * {@code code}/{@code rows} 一并过滤掉（实测整包变空），所以这里显式在控制器出口脱敏。
     * 管理端接口不经过此处，编辑器仍能拿到完整字段。</p>
     */
    private Article stripInternalFields(Article article)
    {
        if (article == null)
        {
            return null;
        }
        article.setContentMd(null);
        article.setAuthorId(null);
        article.setAuthorName(null);
        // delFlag 的 getter 在 null 时会默认回 0（只表示未删除，非敏感信息），这里仍显式置空以表明意图
        article.setDelFlag(null);
        article.setTagIds(null);
        article.setCreateBy(null);
        article.setUpdateBy(null);
        article.setRemark(null);
        return article;
    }

    private List<Article> stripInternalFields(List<Article> articles)
    {
        if (articles != null)
        {
            for (Article article : articles)
            {
                stripInternalFields(article);
            }
        }
        return articles;
    }
}
