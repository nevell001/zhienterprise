package com.zhi.system.service.impl;

import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import com.zhi.common.utils.DateUtils;
import com.zhi.common.utils.SecurityUtils;
import com.zhi.common.core.domain.model.LoginUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import com.zhi.common.cache.annotation.SiteCacheable;
import com.zhi.common.cache.annotation.SiteCacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.zhi.system.mapper.ArticleMapper;
import com.zhi.system.mapper.ArticleRevisionMapper;
import com.zhi.system.mapper.ArticleTagMapper;
import com.zhi.system.mapper.CommentMapper;
import com.zhi.system.mapper.DailyStatsMapper;
import com.zhi.system.mapper.LikeMapper;
import com.zhi.system.mapper.NotificationMapper;
import com.zhi.system.mapper.TagMapper;
import com.zhi.system.mapper.VisitLogMapper;
import com.zhi.system.domain.Article;
import com.zhi.system.domain.ArticleRevision;
import com.zhi.system.domain.ArticleTag;
import com.zhi.system.domain.Tag;
import com.zhi.system.service.IArticleService;
import com.zhi.common.exception.DuplicateArticleTitleException;
import com.zhi.common.exception.ServiceException;

/**
 * 博客文章Service业务层处理
 * 
 * @author nevell
 * @date 2025-07-18
 */
@Service
public class ArticleServiceImpl implements IArticleService
{
    private static final Logger logger = LoggerFactory.getLogger(ArticleServiceImpl.class);

    /** 每篇文章最多保留的修订版本数（可在 application.yml 中调整） */
    @Value("${article.revision.max-count:20}")
    private int revisionMaxCount = 20;

    /** 修订版本最长保留天数（0=不限；默认 180 天） */
    @Value("${article.revision.max-age-days:180}")
    private int revisionMaxAgeDays = 180;

    /** 每篇文章修订历史总字节上限（0=不限；默认 20MB，按字段字节近似） */
    @Value("${article.revision.max-total-bytes:20971520}")
    private long revisionMaxTotalBytes = 20L * 1024 * 1024;

    @Autowired
    private ArticleMapper articleMapper;

    @Autowired
    private ArticleRevisionMapper articleRevisionMapper;

    @Autowired
    private ArticleTagMapper articleTagMapper;

    @Autowired
    private TagMapper tagMapper;

    @Autowired
    private CommentMapper commentMapper;

    @Autowired
    private LikeMapper likeMapper;

    @Autowired
    private NotificationMapper notificationMapper;

    @Autowired
    private DailyStatsMapper dailyStatsMapper;

    @Autowired
    private VisitLogMapper visitLogMapper;

    @Autowired
    private com.zhi.common.core.redis.RedisCache redisCache;

    @Autowired
    private com.zhi.common.cache.UnifiedCacheManager cacheManager;

    @Autowired(required = false)
    private DataSource dataSource;

    private volatile Boolean mysqlDatabase;

    /**
     * 查询博客文章
     *
     * @param id 博客文章主键
     * @return 博客文章
     */
    @Override
    public Article selectArticleById(Long id)
    {
        Article article = articleMapper.selectArticleById(id);
        if (article != null) {
            // 查询文章关联的标签
            List<Tag> tags = tagMapper.selectTagsByArticleId(id);
            article.setTags(tags);
            
            // 设置标签ID列表
            List<Long> tagIds = new ArrayList<>();
            if (tags != null) {
                for (Tag tag : tags) {
                    if (tag != null && tag.getId() != null) {
                        tagIds.add(tag.getId());
                    }
                }
            }
            article.setTagIds(tagIds);
        }
        return article;
    }

    /**
     * 查询博客文章列表
     *
     * @param article 博客文章
     * @return 博客文章
     */
    @Override
    public List<Article> selectArticleListForExport(Article article)
    {
        return articleMapper.selectArticleListForExport(article);
    }

    @Override
    public List<Article> selectSitemapArticles()
    {
        return articleMapper.selectSitemapArticles();
    }

    @Override
    // 移除缓存以确保前台始终显示最新数据
    public List<Article> selectArticleList(Article article)
    {
        List<Article> articleList = articleMapper.selectArticleList(article);
        loadTagsForArticles(articleList);
        return articleList;
    }

    /**
     * 批量加载文章的标签数据（优化为 Stream 映射）
     *
     * @param articleList 文章列表
     */
    private void loadTagsForArticles(List<Article> articleList) {
        if (articleList == null || articleList.isEmpty()) {
            return;
        }

        List<Long> articleIds = articleList.stream()
                .filter(a -> a != null && a.getId() != null)
                .map(Article::getId)
                .toList();

        if (articleIds.isEmpty()) {
            return;
        }

        List<Map<String, Object>> tagMappings = tagMapper.selectTagsByArticleIds(articleIds);

        Map<Long, List<Tag>> tagsMap = tagMappings.stream()
                .filter(m -> m.get("articleId") != null)
                .collect(java.util.stream.Collectors.groupingBy(
                        m -> (Long) m.get("articleId"),
                        java.util.stream.Collectors.mapping(m -> {
                            Tag tag = new Tag();
                            tag.setId((Long) m.get("id"));
                            tag.setName((String) m.get("name"));
                            tag.setDescription((String) m.get("description"));
                            tag.setColor((String) m.get("color"));
                            tag.setIcon((String) m.get("icon"));
                            tag.setDelFlag((Integer) m.get("delFlag"));
                            return tag;
                        }, java.util.stream.Collectors.toList())
                ));

        articleList.stream()
                .filter(a -> a != null && a.getId() != null)
                .forEach(article -> {
                    List<Tag> tags = tagsMap.getOrDefault(article.getId(), new ArrayList<>());
                    article.setTags(tags);
                    // 过滤掉 ID 为 null 的标签
                    article.setTagIds(tags.stream()
                            .filter(t -> t != null && t.getId() != null)
                            .map(Tag::getId)
                            .toList());
                });
    }


    /**
     * 按别名查询文章（仅命中已发布且未删除的文章）
     */
    public Article selectArticleBySlug(String slug)
    {
        return articleMapper.selectArticleBySlug(slug);
    }

    /**
     * 校验并规范化文章别名：可空；非空时仅允许字母/数字/下划线/连字符，且全站唯一（未删除范围）
     */
    private void validateSlug(Article article)
    {
        String slug = article.getSlug();
        if (slug == null || slug.trim().isEmpty()) {
            // 未填别名统一落 NULL：uk_article_slug_alive 的函数索引虽已排除空串，
            // 但 '' 与 NULL 混存会让「有没有别名」变成两种判断方式（sitemap、伪静态回退都受影响）
            article.setSlug(null);
            return;
        }
        slug = slug.trim();
        if (!slug.matches("[A-Za-z0-9_-]{1,100}")) {
            throw new IllegalArgumentException("文章别名只允许字母、数字、下划线与连字符（1-100 个字符）");
        }
        Article exist = articleMapper.selectAnyArticleBySlug(slug);
        if (exist != null && !exist.getId().equals(article.getId())) {
            throw new IllegalArgumentException("文章别名已存在：" + slug);
        }
        article.setSlug(slug);
    }

    /**
     * 新增博客文章
     *
     * 必须清缓存：新增文章后前台搜索（sitecache:search:*，10 分钟 TTL）与热门列表
     * （sitecache:hot:*）都会返回旧结果 —— 此前该方法无任何失效注解，新发布内容最长
     * 10 分钟"搜不到"。
     *
     * 注意 keyPattern 才是按通配符清除（deleteByPattern → Redis SCAN MATCH），
     * value() 是**字面**删除、不支持通配符，因此这里只依赖 keyPattern。
     *
     * @param article 博客文章
     * @return 结果
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    @SiteCacheEvict(keyPattern = "sitecache:*")
    public int insertArticle(Article article)
    {
        validateArticleContent(article);
        String title = validateArticleTitle(article.getTitle());
        article.setTitle(title);
        validateSlug(article);
        article.setCreateTime(DateUtils.getNowDate());
        article.setAuthorId(com.zhi.common.utils.SecurityUtils.getLoginUser().getUser().getUserId());
        article.setAuthorName(com.zhi.common.utils.SecurityUtils.getLoginUser().getUser().getNickName());
        setDefaultValues(article);
        
        try {
            int result = articleMapper.insertArticle(article);
            processTagAssociations(article);
            saveRevision(article.getId(), false);
            return result;
        } catch (Exception e) {
            handleInsertException(e);
            throw e;
        }
    }

    /**
     * 验证文章内容
     */
    private void validateArticleContent(Article article)
    {
        if (article.getContent() == null || article.getContent().trim().isEmpty()) {
            throw new IllegalArgumentException("文章内容不能为空");
        }
    }

    /**
     * 验证文章标题
     */
    private String validateArticleTitle(String title)
    {
        if (title == null || title.trim().isEmpty()) {
            throw new IllegalArgumentException("文章标题不能为空");
        }
        title = title.trim();
        Article exist = articleMapper.selectArticleByTitle(title);
        if (exist != null) {
            throw new IllegalArgumentException("文章标题已存在");
        }
        return title;
    }

    /**
     * 设置默认值
     */
    private void setDefaultValues(Article article)
    {
        // format 是 NOT NULL 语义（前端/接口可能不传），插入时补默认 html
        if (article.getFormat() == null || article.getFormat().trim().isEmpty()) {
            article.setFormat("html");
        }
        if (article.getDelFlag() == null) {
            article.setDelFlag(0L);
        }
        if (article.getViewCount() == null) {
            article.setViewCount(0L);
        }
        if (article.getLikeCount() == null) {
            article.setLikeCount(0L);
        }
        if (article.getCommentCount() == null) {
            article.setCommentCount(0L);
        }
        if (article.getStatus() == null) {
            article.setStatus(0L);
        }
    }

    /**
     * 处理标签关联
     */
    private void processTagAssociations(Article article)
    {
        if (article.getTagIds() == null || article.getTagIds().isEmpty()) {
            return;
        }
        
        for (Object tagIdObj : article.getTagIds()) {
            Long tagId = convertToLong(tagIdObj);
            if (tagId != null) {
                ArticleTag articleTag = new ArticleTag();
                articleTag.setArticleId(article.getId());
                articleTag.setTagId(tagId);
                articleTagMapper.insertArticleTag(articleTag);
            }
        }
    }

    /**
     * 将对象转换为 Long 类型
     */
    private Long convertToLong(Object obj)
    {
        if (obj instanceof Long) {
            return (Long) obj;
        }
        if (obj instanceof Integer) {
            return ((Integer) obj).longValue();
        }
        if (obj instanceof String) {
            try {
                return Long.parseLong((String) obj);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    /**
     * 处理插入异常
     */
    private void handleInsertException(Exception e)
    {
        String message = e.getMessage();
        if (message == null) {
            return;
        }
        // 必须按索引名区分：zhi_article 上同时有 uk_article_title_alive 与 uk_article_slug_alive
        // 两个唯一函数索引，只看 "Duplicate entry" 会把并发写重复**别名**报成「文章标题已存在」，
        // 用户照着提示改标题也没用。MySQL 的报错文本里带 key '<索引名>'。
        if (message.contains("uk_article_slug_alive")) {
            throw new IllegalArgumentException("文章别名已被占用（可能与同时提交冲突），请更换别名后重试");
        }
        if (message.contains("Duplicate entry")) {
            throw new DuplicateArticleTitleException("文章标题已存在");
        }
    }

    /**
     * 修改博客文章
     * 
     * @param article 博客文章
     * @return 结果
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    @SiteCacheEvict(keyPattern = "sitecache:*")
    public int updateArticle(Article article)
    {
        if (article.getId() == null) {
            throw new IllegalArgumentException("文章ID不能为空");
        }
        String title = article.getTitle();
        if (title == null || title.trim().isEmpty()) {
            throw new IllegalArgumentException("文章标题不能为空");
        }
        title = title.trim();
        article.setTitle(title);
        Article exist = articleMapper.selectArticleByTitle(title);
        if (exist != null && !exist.getId().equals(article.getId())) {
            throw new IllegalArgumentException("文章标题已存在");
        }
        validateSlug(article);
        // 如果只更新状态等其他字段，不校验标题和唯一性
        article.setUpdateTime(DateUtils.getNowDate());
        // 确保delFlag有默认值
        if (article.getDelFlag() == null) {
            article.setDelFlag(0L);
        }
        try {
            // 只有显式传入 tagIds 才更新标签关联，避免 API 调用方漏传时清空文章标签。
            // 标签更新与正文同事务，且必须在保存修订快照之前完成，回滚才能还原完整版本。
            int result = articleMapper.updateArticle(article);
            if (result > 0) {
                if (article.getTagIds() != null) {
                    updateArticleTagRelations(article.getId(), article.getTagIds());
                }
                saveRevision(article.getId(), false);
            }
            return result;
        } catch (Exception e) {
            // 检查是否为数据库唯一索引冲突
            if (e.getMessage() != null && e.getMessage().contains("Duplicate entry")) {
                throw new DuplicateArticleTitleException("文章标题已存在，请更换标题！");
            }
            throw e;
        }
    }

    @Override
    public List<ArticleRevision> selectArticleRevisions(Long articleId)
    {
        if (articleId == null) {
            return new ArrayList<>();
        }
        return articleRevisionMapper.selectRevisionList(articleId);
    }

    @Override
    public ArticleRevision selectArticleRevision(Long revisionId)
    {
        if (revisionId == null) {
            return null;
        }
        return articleRevisionMapper.selectRevisionById(revisionId);
    }

    /**
     * 恢复到历史版本：先保存当前内容（含当前标签），再用版本快照覆盖内容字段。
     *
     * 回滚正文、摘要、封面、分类、SEO、slug、卖点/规格/图集/流程与标签快照；
     * 保留当前内容类型（article_type）/状态/置顶/推荐/定时发布时间，不改变发布状态。
     * 旧版本没有标签快照（tag_ids 为 null）时保留当前标签，不误清空。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    @SiteCacheEvict(keyPattern = "sitecache:*")
    public int restoreArticleRevision(Long revisionId)
    {
        ArticleRevision revision = articleRevisionMapper.selectRevisionById(revisionId);
        if (revision == null) {
            throw new ServiceException("历史版本不存在");
        }
        Article article = articleMapper.selectArticleById(revision.getArticleId());
        if (article == null) {
            throw new ServiceException("文章不存在");
        }
        if (!Long.valueOf(0L).equals(article.getDelFlag())) {
            throw new ServiceException("文章在回收站中，请先恢复文章再回滚版本");
        }
        if (revision.getTitle() != null) {
            Article exist = articleMapper.selectArticleByTitle(revision.getTitle());
            if (exist != null && !exist.getId().equals(article.getId())) {
                throw new ServiceException(
                        "标题「" + revision.getTitle() + "」已被其他文章占用，无法恢复到该版本");
            }
        }
        if (revision.getSlug() != null && !revision.getSlug().trim().isEmpty()) {
            Article slugExist = articleMapper.selectAnyArticleBySlug(revision.getSlug().trim());
            if (slugExist != null && !slugExist.getId().equals(article.getId())) {
                throw new ServiceException(
                        "文章别名「" + revision.getSlug() + "」已被其他文章占用，无法恢复到该版本");
            }
        }
        // 回滚前先记录当前内容（含当前标签），用户可再次恢复到回滚前的版本
        saveRevision(article.getId(), true);
        int rows = articleMapper.restoreArticleFromRevision(revision);
        if (rows > 0 && revision.getTagIds() != null) {
            // 旧版本里没有 tag_ids（null）时保留当前标签；有快照（含空串）时完整还原
            updateArticleTagRelations(article.getId(), parseTagIdCsv(revision.getTagIds()));
        }
        return rows;
    }

    /**
     * 保存文章内容快照。
     *
     * @param articleId 文章ID
     * @param force     true=无论内容是否变化都记录（回滚前保护当前内容）
     */
    private void saveRevision(Long articleId, boolean force)
    {
        if (articleId == null) {
            return;
        }
        Article current = articleMapper.selectArticleById(articleId);
        if (current == null) {
            return;
        }
        ArticleRevision latest = articleRevisionMapper.selectLatestRevision(articleId);
        String tagSnapshot = serializeTagIds(articleTagMapper.selectTagIdsByArticleId(articleId));
        String latestTagSnapshot = latest == null || latest.getTagIds() == null ? "" : latest.getTagIds();
        if (!force && latest != null && sameRevisionContent(current, latest)
                && Objects.equals(tagSnapshot, latestTagSnapshot)) {
            return;
        }
        ArticleRevision revision = ArticleRevision.fromArticle(current);
        revision.setTagIds(tagSnapshot);
        revision.setRevisionNo(latest == null ? 1 : latest.getRevisionNo() + 1);
        try {
            LoginUser loginUser = SecurityUtils.getLoginUser();
            if (loginUser != null && loginUser.getUser() != null) {
                revision.setEditorId(loginUser.getUser().getUserId());
                revision.setEditorName(loginUser.getUser().getNickName());
            }
        } catch (Exception e) {
            // 定时任务等无登录上下文的写路径不记录编辑人
            logger.debug("保存修订历史时无法获取登录用户: {}", e.getMessage());
        }
        revision.setCreateTime(DateUtils.getNowDate());
        articleRevisionMapper.insertRevision(revision);
        pruneRevisions(articleId);
    }

    /**
     * 修订历史保留策略：每篇最多 max-count 版、最长 max-age-days 天、总字节不超过 max-total-bytes；
     * 始终保留最新一版（当前内容），其余超出部分从最旧版本开始删除。
     */
    int pruneRevisions(Long articleId)
    {
        if (articleId == null)
        {
            return 0;
        }
        List<ArticleRevision> history = articleRevisionMapper.selectRevisionList(articleId);
        if (history == null || history.size() <= 1)
        {
            return 0;
        }
        int deleted = 0;
        Integer deleteUpTo = null;

        int maxCount = Math.max(1, revisionMaxCount);
        if (history.size() > maxCount)
        {
            deleteUpTo = history.get(maxCount).getRevisionNo();
        }
        if (revisionMaxAgeDays > 0)
        {
            long cutoffMillis = System.currentTimeMillis() - revisionMaxAgeDays * 24L * 3600L * 1000L;
            for (int i = 1; i < history.size(); i++)
            {
                ArticleRevision item = history.get(i);
                if (item.getCreateTime() != null && item.getCreateTime().getTime() < cutoffMillis
                        && item.getRevisionNo() != null)
                {
                    deleteUpTo = deleteUpTo == null ? item.getRevisionNo()
                        : Math.max(deleteUpTo, item.getRevisionNo());
                }
            }
        }
        if (deleteUpTo != null)
        {
            final int cutoffNo = deleteUpTo;
            deleted += articleRevisionMapper.deleteRevisionsUpTo(articleId, cutoffNo);
            history.removeIf(item -> item.getRevisionNo() != null && item.getRevisionNo() <= cutoffNo);
        }
        if (revisionMaxTotalBytes > 0)
        {
            // 至少保留最新一版；每次只删最旧一版并重新统计，避免 20MB 上限被长文版本持续突破
            while (history.size() > 1)
            {
                long bytes = articleRevisionMapper.selectRevisionStorageBytes(articleId);
                if (bytes <= revisionMaxTotalBytes)
                {
                    break;
                }
                ArticleRevision oldest = history.get(history.size() - 1);
                if (oldest == null || oldest.getRevisionNo() == null)
                {
                    break;
                }
                deleted += articleRevisionMapper.deleteRevisionsUpTo(articleId, oldest.getRevisionNo());
                history.remove(history.size() - 1);
            }
        }
        return deleted;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int pruneAllRevisionHistories()
    {
        List<Long> articleIds = articleRevisionMapper.selectArticleIdsWithRevisions();
        if (articleIds == null || articleIds.isEmpty())
        {
            return 0;
        }
        int deleted = 0;
        for (Long articleId : articleIds)
        {
            deleted += pruneRevisions(articleId);
        }
        return deleted;
    }

    /** 标签 ID 列表 → 规范化快照（升序、去重、逗号分隔；无标签为空串） */
    private String serializeTagIds(List<Long> tagIds)
    {
        if (tagIds == null || tagIds.isEmpty())
        {
            return "";
        }
        java.util.TreeSet<Long> sorted = new java.util.TreeSet<>();
        for (Long tagId : tagIds)
        {
            if (tagId != null)
            {
                sorted.add(tagId);
            }
        }
        return String.join(",", sorted.stream().map(String::valueOf).toList());
    }

    /** 快照字符串 → 标签 ID 列表（忽略空项与非法值） */
    private List<Long> parseTagIdCsv(String csv)
    {
        List<Long> tagIds = new ArrayList<>();
        if (csv == null || csv.trim().isEmpty())
        {
            return tagIds;
        }
        for (String part : csv.split(","))
        {
            String trimmed = part.trim();
            if (trimmed.isEmpty())
            {
                continue;
            }
            try
            {
                tagIds.add(Long.parseLong(trimmed));
            }
            catch (NumberFormatException ignored)
            {
                // 历史脏数据忽略单个非法项，不影响其它标签还原
            }
        }
        return tagIds;
    }

    /** 内容是否与最新版本一致（状态/置顶/推荐变化不产生新版本） */
    private boolean sameRevisionContent(Article article, ArticleRevision revision)
    {
        return Objects.equals(article.getTitle(), revision.getTitle())
                && Objects.equals(article.getSummary(), revision.getSummary())
                && Objects.equals(article.getContent(), revision.getContent())
                && Objects.equals(article.getContentMd(), revision.getContentMd())
                && Objects.equals(article.getFormat(), revision.getFormat())
                && Objects.equals(article.getCoverUrl(), revision.getCoverUrl())
                && Objects.equals(article.getCategoryId(), revision.getCategoryId())
                && Objects.equals(article.getIndustry(), revision.getIndustry())
                && Objects.equals(article.getScenario(), revision.getScenario())
                && Objects.equals(article.getSeoTitle(), revision.getSeoTitle())
                && Objects.equals(article.getSeoKeywords(), revision.getSeoKeywords())
                && Objects.equals(article.getSeoDescription(), revision.getSeoDescription())
                && Objects.equals(article.getSlug(), revision.getSlug())
                && Objects.equals(article.getSellingPoints(), revision.getSellingPoints())
                && Objects.equals(article.getSpecTable(), revision.getSpecTable())
                && Objects.equals(article.getGallery(), revision.getGallery())
                && Objects.equals(article.getProcessSteps(), revision.getProcessSteps());
    }

    /**
     * 批量删除博客文章（逻辑删除，进入回收站）
     *
     * 保留标签关联：恢复时无需重建。彻底删除走 {@link #purgeArticleByIds(Long[])}。
     *
     * @param ids 需要删除的博客文章主键
     * @return 结果
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    @SiteCacheEvict(keyPattern = "sitecache:*")
    public int deleteArticleByIds(Long[] ids)
    {
        return articleMapper.deleteArticleByIds(ids);
    }

    /**
     * 删除博客文章信息（逻辑删除，进入回收站）
     *
     * 必须清缓存：删除后前台列表/搜索/热门仍会返回该文章（缓存未失效）。
     *
     * @param id 博客文章主键
     * @return 结果
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    @SiteCacheEvict(keyPattern = "sitecache:*")
    public int deleteArticleById(Long id)
    {
        return articleMapper.deleteArticleById(id);
    }

    /**
     * 从回收站恢复文章
     *
     * 恢复前校验标题：软删除期间标题可能已被新文章占用（唯一索引只约束未删除行）。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    @SiteCacheEvict(keyPattern = "sitecache:*")
    public int restoreArticleByIds(Long[] ids)
    {
        if (ids == null || ids.length == 0) {
            return 0;
        }
        List<Long> restorable = new ArrayList<>();
        for (Long id : ids) {
            Article article = articleMapper.selectArticleById(id);
            if (article == null || !Long.valueOf(2L).equals(article.getDelFlag())) {
                continue;
            }
            Article exist = articleMapper.selectArticleByTitle(article.getTitle());
            if (exist != null && !exist.getId().equals(id)) {
                throw new ServiceException(
                        "文章「" + article.getTitle() + "」的标题已被占用，无法恢复");
            }
            if (article.getSlug() != null && !article.getSlug().trim().isEmpty()) {
                Article slugExist = articleMapper.selectAnyArticleBySlug(article.getSlug().trim());
                if (slugExist != null && !slugExist.getId().equals(id)) {
                    throw new ServiceException(
                            "文章「" + article.getTitle() + "」的别名「" + article.getSlug() + "」已被占用，无法恢复");
                }
            }
            restorable.add(id);
        }
        if (restorable.isEmpty()) {
            return 0;
        }
        return articleMapper.restoreArticleByIds(restorable.toArray(new Long[0]));
    }

    /**
     * 彻底删除回收站中的文章（物理删除，不可恢复）
     *
     * 只处理确实处于回收站的行，避免误传在线文章 ID 时先删掉其标签关联。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    @SiteCacheEvict(keyPattern = "sitecache:*")
    public int purgeArticleByIds(Long[] ids)
    {
        if (ids == null || ids.length == 0) {
            return 0;
        }
        List<Long> purgable = new ArrayList<>();
        for (Long id : ids) {
            Article article = articleMapper.selectArticleById(id);
            if (article != null && Long.valueOf(2L).equals(article.getDelFlag())) {
                purgable.add(id);
            }
        }
        if (purgable.isEmpty()) {
            return 0;
        }
        Long[] purgableIds = purgable.toArray(new Long[0]);
        for (Long id : purgable) {
            articleTagMapper.deleteByArticleId(id);
        }
        // 关联数据一并清理，避免「彻底删除」后在评论/通知/统计里留下指向不存在文章的孤儿行
        List<Long> commentIds = commentMapper.selectCommentIdsByArticleIds(purgableIds);
        if (commentIds != null && !commentIds.isEmpty()) {
            likeMapper.deleteCommentLikesByCommentIds(commentIds);
        }
        commentMapper.deleteCommentsByArticleIds(purgableIds);
        notificationMapper.deleteNotificationsByArticleIds(purgableIds);
        dailyStatsMapper.deleteDailyStatsByArticleIds(purgableIds);
        visitLogMapper.deleteVisitLogsByTargetIds("article", purgableIds);
        articleRevisionMapper.deleteRevisionsByArticleIds(purgableIds);
        return articleMapper.purgeArticleByIds(purgableIds);
    }

    @Override
    public void addViewCount(Long id) {
        addViewCount(id, null);
    }

    @Override
    public void addViewCount(Long id, String viewerKey) {
        // 使用 Redis 缓冲浏览量增量，由 ArticleViewSyncTask 定时批量同步到数据库
        String key = "zhi:article:view:" + id;

        // 按访问者去重：同一访问者 24 小时内对同一文章只计一次文章总浏览量
        if (viewerKey != null && !viewerKey.isEmpty()) {
            String dedupeKey = "zhi:article:viewed:" + id + ":" + viewerKey;
            if (Boolean.FALSE.equals(redisCache.hasKey(dedupeKey))) {
                redisCache.incrementCacheObject(key, 1);
                redisCache.setCacheObject(dedupeKey, "1", 24, TimeUnit.HOURS);
            }
            // 每日 PV/UV 与访问明细按“每次访问”统计（PV=访问次数，UV=当日去重访客），
            // 不受上面 24 小时文章浏览量去重影响，避免跨日访问漏计 UV
            recordDailyPvUv(id, viewerKey);
            return;
        }
        redisCache.incrementCacheObject(key, 1);
    }

    /**
     * 维护当日 PV/UV 的 Redis 计数（由定时任务按日汇总入 zhi_article_daily_stats）
     */
    private void recordDailyPvUv(Long articleId, String viewerKey) {
        try {
            String date = DateUtils.parseDateToStr("yyyyMMdd", DateUtils.getNowDate());
            String pvKey = "zhi:article:pv:" + date + ":" + articleId;
            redisCache.incrementCacheObject(pvKey, 1);

            // UV：以“日+文章+访客”去重键判断是否新的独立访客
            String uvDedupeKey = "zhi:article:uview:" + date + ":" + articleId + ":" + viewerKey;
            if (Boolean.FALSE.equals(redisCache.hasKey(uvDedupeKey))) {
                redisCache.incrementCacheObject("zhi:article:uv:" + date + ":" + articleId, 1);
                // 覆盖跨日边界，避免深夜访问被连续两天重复计数
                redisCache.setCacheObject(uvDedupeKey, "1", 48, TimeUnit.HOURS);
            }
        } catch (Exception e) {
            logger.warn("记录当日 PV/UV 失败: articleId={}, error={}", articleId, e.getMessage());
        }
    }

    @Override
    public Article getPrevArticle(Long id) {
        return articleMapper.getPrevArticle(id);
    }

    @Override
    public Article getNextArticle(Long id) {
        return articleMapper.getNextArticle(id);
    }

    @Override
    public List<Article> selectArticlesByTagId(Long tagId) {
        List<Article> articleList = articleMapper.selectArticlesByTagId(tagId);
        loadTagsForArticles(articleList);
        return articleList;
    }

    @Override
    // 键写作"#keyword:#article"即可：CacheAspect 会代入实参（长对象只入哈希），
    // 并把 PageHelper 的当前页码并进键 —— 否则第 2 页会命中第 1 页的缓存
    @SiteCacheable(key = "sitecache:search:#keyword:#article", ttl = 10, timeUnit = TimeUnit.MINUTES)
    public List<Article> searchArticles(String keyword, Article article) {
        List<Article> articleList;
        boolean useFullText = keyword != null && !keyword.trim().isEmpty() && isMysqlDatabase()
                && !isFullTextSuppressed();
        if (useFullText) {
            try {
                articleList = articleMapper.searchArticlesFullText(keyword, article);
            } catch (org.springframework.jdbc.UncategorizedSQLException ex) {
                // 只有「真的没有 FULLTEXT 索引」（MySQL 1191）才允许降级到 LIKE。
                // 连接抖动、主备切换、锁等待超时同样会被翻译成 UncategorizedSQLException，
                // 一并吞掉就等于把数据库故障伪装成「搜索变慢了一点」。
                if (!isMissingFullTextIndex(ex))
                {
                    throw ex;
                }
                fullTextDisabledUntil = System.currentTimeMillis() + FULLTEXT_RETRY_SECONDS * 1000L;
                logger.warn("FULLTEXT 索引缺失，降级到 LIKE 搜索，{} 秒内不再尝试全文搜索；"
                        + "请执行 sql/00_init_database.sql 补齐 ft_article_title_content 索引。原因: {}",
                        FULLTEXT_RETRY_SECONDS, ex.getMessage());
                articleList = articleMapper.searchArticles(keyword, article);
            }
            // FULLTEXT 返回空结果时也降级到 LIKE（FULLTEXT 可能因停用词/min_token_size 漏掉结果）
            if (articleList.isEmpty()) {
                logger.info("FULLTEXT 搜索无结果，尝试 LIKE 降级搜索。关键词: {}", keyword);
                articleList = articleMapper.searchArticles(keyword, article);
            }
        } else {
            articleList = articleMapper.searchArticles(keyword, article);
        }
        loadTagsForArticles(articleList);
        return articleList;
    }

    /**
     * FULLTEXT 索引缺失时的降级重试间隔（秒）。
     *
     * <p>旧实现是一次失败就 {@code fullTextDisabled = true} 且全仓无任何复位写入点：
     * 一次连接抖动就能让整个 JVM 永久改用 {@code content like '%kw%'} 的 longtext 全表扫描，
     * 只留一行 WARN、没有指标、只能靠重启自愈 —— 降级本身从此掩盖「索引其实存在/不存在」。</p>
     */
    private static final long FULLTEXT_RETRY_SECONDS = 300L;

    /** 降级到期时间戳；当前时间早于它表示仍在降级窗口内 */
    private volatile long fullTextDisabledUntil = 0L;

    /** 是否处于「暂不尝试 FULLTEXT」的窗口内（包级可见，便于测试与后续接入健康指示） */
    boolean isFullTextSuppressed()
    {
        return System.currentTimeMillis() < fullTextDisabledUntil;
    }

    @Override
    public boolean isFullTextDegraded()
    {
        return isFullTextSuppressed();
    }

    /**
     * 异常链里是否为 MySQL 1191（ER_FULLTEXT_NOT_FOUND：查询的列上没有全文索引）
     */
    private boolean isMissingFullTextIndex(Throwable error)
    {
        for (Throwable current = error; current != null; current = current.getCause())
        {
            if (current instanceof java.sql.SQLException sql
                    && (sql.getErrorCode() == 1191
                        || (sql.getMessage() != null && sql.getMessage().contains("FULLTEXT index"))))
            {
                return true;
            }
            if (current == current.getCause())
            {
                break;
            }
        }
        return false;
    }

    private boolean isMysqlDatabase() {
        if (mysqlDatabase != null) {
            return mysqlDatabase;
        }
        if (dataSource == null) {
            mysqlDatabase = false;
            return false;
        }
        try (java.sql.Connection connection = dataSource.getConnection()) {
            String productName = connection.getMetaData().getDatabaseProductName();
            mysqlDatabase = productName != null && productName.toLowerCase().contains("mysql");
        } catch (Exception e) {
            mysqlDatabase = false;
        }
        return mysqlDatabase;
    }

    /**
     * 插入文章标签关联关系
     *
     * @param articleId 文章ID
     * @param tagIds 标签ID列表
     * @return 结果
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    @SiteCacheEvict(keyPattern = "sitecache:tag:*")
    public int insertArticleTagRelations(Long articleId, List<Long> tagIds) {
        if (tagIds == null || tagIds.isEmpty()) {
            return 0;
        }
        
        int result = 0;
        for (Long tagId : tagIds) {
            ArticleTag articleTag = new ArticleTag();
            articleTag.setArticleId(articleId);
            articleTag.setTagId(tagId);
            result += articleTagMapper.insertArticleTag(articleTag);
        }
        return result;
    }

    /**
     * 更新文章标签关联关系
     *
     * @param articleId 文章ID
     * @param tagIds 标签ID列表
     * @return 结果
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    @SiteCacheEvict(keyPattern = "sitecache:tag:*")
    public int updateArticleTagRelations(Long articleId, List<Long> tagIds) {
        // 先删除原有关联
        deleteArticleTagRelations(articleId);
        
        // 插入新的关联
        return insertArticleTagRelations(articleId, tagIds);
    }

    /**
     * 删除文章标签关联关系
     *
     * @param articleId 文章ID
     * @return 结果
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    @SiteCacheEvict(keyPattern = "sitecache:tag:*")
    public int deleteArticleTagRelations(Long articleId) {
        return articleTagMapper.deleteByArticleId(articleId);
    }

    /**
     * 批量更新文章状态
     *
     * @param ids 文章ID列表
     * @param status 状态
     * @return 结果
     */
    /**
     * 批量修改文章状态（发布/下架）
     *
     * 必须清缓存：状态变更直接决定文章是否出现在前台列表与搜索结果，
     * 失效缺失会让"已下架的文章仍可搜到 / 新发布的文章搜不到"，直到 TTL 到期。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    @SiteCacheEvict(keyPattern = "sitecache:*")
    public int updateArticleStatus(List<Long> ids, Integer status) {
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        
        int result = 0;
        for (Long id : ids) {
            // 先查询文章，验证标题是否为空
            Article existingArticle = articleMapper.selectArticleById(id);
            if (existingArticle != null) {
                // 当状态为发布时，校验标题是否为空
                if (status == 1 && (existingArticle.getTitle() == null || existingArticle.getTitle().trim().isEmpty())) {
                    throw new IllegalArgumentException("文章标题不能为空");
                }
                
                // 创建更新对象，仅设置必要字段
                Article article = new Article();
                article.setId(id);
                article.setStatus(status.longValue());
                article.setUpdateTime(DateUtils.getNowDate());
                result += articleMapper.updateArticle(article);
            }
        }
        return result;
    }

    /**
     * 定时发布：将已到发布时间的定时文章（status=2）置为已发布
     *
     * <p>本方法每分钟被调度一次，不能无条件清空所有 Redis 键：浏览量缓冲（zhi:article:view:*）、
     * PV/UV 去重键和接口限流键与内容缓存共用 zhi: 前缀。内容缓存统一放在独立的
     * {@code sitecache:} 命名空间，这里只清该命名空间，且仅在确有文章被发布时才清。</p>
     *
     * @return 发布的文章数量
     */
    @Override
    public int publishScheduledArticles() {
        int published = articleMapper.publishScheduledArticles();
        if (published > 0) {
            cacheManager.deleteByPattern("sitecache:*");
        }
        return published;
    }

    /**
     * 查询博客文章数量
     * 
     * @param article 查询条件
     * @return 文章数量
     */
    @Override
    public Long selectArticleCount(Article article)
    {
        return articleMapper.selectArticleCount(article);
    }

    /**
     * 获取文章总浏览量
     * 
     * @return 总浏览量
     */
    @Override
    public Long selectTotalViewCount()
    {
        return articleMapper.selectTotalViewCount();
    }

    /**
     * 获取文章平均浏览量
     *
     * @return 平均浏览量
     */
    @Override
    public Double selectAverageViewCount()
    {
        return articleMapper.selectAverageViewCount();
    }

    /**
     * 获取文章发布趋势（按月统计）
     *
     * @return 文章发布趋势数据
     */
    @Override
    public List<Map<String, Object>> selectArticleTrend()
    {
        return articleMapper.selectArticleTrend();
    }

    /**
     * 查询博客文章列表（带缓存，用于热门文章）
     *
     * @param article 博客文章
     * @return 博客文章集合
     */
    @Override
    @SiteCacheable(key = "sitecache:hot:#article", ttl = 60, timeUnit = TimeUnit.MINUTES)
    public List<Article> selectArticleListWithCache(Article article)
    {
        return selectArticleList(article);
    }

    /**
     * 获取热门文章（按浏览量降序排序）
     *
     * @param article 查询条件
     * @return 热门文章列表
     */
    @Override
    public List<Article> selectHotArticles(Article article)
    {
        return articleMapper.selectHotArticles(article);
    }

    /**
     * 批量更新文章置顶状态
     *
     * @param ids 文章ID列表
     * @param isTop 置顶状态（0-不置顶，1-置顶）
     * @return 结果
     */
    @Override
    @SiteCacheEvict(keyPattern = "sitecache:*")
    public int updateArticleTopStatus(List<Long> ids, Integer isTop)
    {
        if (ids == null || ids.isEmpty())
        {
            return 0;
        }
        return articleMapper.updateArticleTopStatus(ids, isTop);
    }

    /**
     * 批量更新文章推荐状态
     *
     * @param ids 文章ID列表
     * @param isRecommend 推荐状态（0-不推荐，1-推荐）
     * @return 结果
     */
    @Override
    @SiteCacheEvict(keyPattern = "sitecache:*")
    public int updateArticleRecommendStatus(List<Long> ids, Integer isRecommend)
    {
        if (ids == null || ids.isEmpty())
        {
            return 0;
        }
        return articleMapper.updateArticleRecommendStatus(ids, isRecommend);
    }

    /**
     * 获取相关文章（基于相同分类）
     *
     * @param id 当前文章ID
     * @return 相关文章列表
     */
    @Override
    public List<Article> selectRelatedArticles(Long id)
    {
        List<Article> relatedList = articleMapper.selectRelatedArticles(id, 6);
        if (relatedList == null || relatedList.isEmpty()) {
            // 如果没有同分类文章，返回热门文章作为推荐
            Article query = new Article();
            query.setStatus(1L);
            query.setDelFlag(0L);
            relatedList = articleMapper.selectHotArticles(query);
            if (relatedList != null && relatedList.size() > 6) {
                relatedList = relatedList.subList(0, 6);
            }
        }
        return relatedList;
    }
}
