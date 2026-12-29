package com.zhi.system.controller.dto;

import java.util.List;

/**
 * 新增/修改文章的请求体（字段白名单）。
 *
 * <p>此前 {@code POST/PUT /system/article} 用 {@code @RequestBody Map<String,Object>} 接收参数，
 * 字段清单只能从解析代码里反推，拼错键会静默变 null。这里把参与写入的字段显式声明出来，
 * 其余字段（delFlag、viewCount、commentCount、createBy/updateBy 等）不再可达。
 * {@code tagIds} 保留 Object 类型以兼容前端同时可能提交数字数组或逗号字符串的历史格式。</p>
 */
public class ArticleUpsertBody
{
    private Long id;
    private String title;
    private String summary;
    private String content;
    private String coverUrl;
    private Long categoryId;
    private Long status;
    private String publishTime;
    private Long isTop;
    private Long isRecommend;
    private Long authorId;
    private String authorName;
    private String articleType;
    private String slug;
    private String industry;
    private String scenario;
    private String seoTitle;
    private String seoKeywords;
    private String seoDescription;
    private String sellingPoints;
    private String specTable;
    private String gallery;
    private String processSteps;
    private String format;
    private String contentMd;
    private Object tagIds;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public String getCoverUrl() { return coverUrl; }
    public void setCoverUrl(String coverUrl) { this.coverUrl = coverUrl; }
    public Long getCategoryId() { return categoryId; }
    public void setCategoryId(Long categoryId) { this.categoryId = categoryId; }
    public Long getStatus() { return status; }
    public void setStatus(Long status) { this.status = status; }
    public String getPublishTime() { return publishTime; }
    public void setPublishTime(String publishTime) { this.publishTime = publishTime; }
    public Long getIsTop() { return isTop; }
    public void setIsTop(Long isTop) { this.isTop = isTop; }
    public Long getIsRecommend() { return isRecommend; }
    public void setIsRecommend(Long isRecommend) { this.isRecommend = isRecommend; }
    public Long getAuthorId() { return authorId; }
    public void setAuthorId(Long authorId) { this.authorId = authorId; }
    public String getAuthorName() { return authorName; }
    public void setAuthorName(String authorName) { this.authorName = authorName; }
    public String getArticleType() { return articleType; }
    public void setArticleType(String articleType) { this.articleType = articleType; }
    public String getSlug() { return slug; }
    public void setSlug(String slug) { this.slug = slug; }
    public String getIndustry() { return industry; }
    public void setIndustry(String industry) { this.industry = industry; }
    public String getScenario() { return scenario; }
    public void setScenario(String scenario) { this.scenario = scenario; }
    public String getSeoTitle() { return seoTitle; }
    public void setSeoTitle(String seoTitle) { this.seoTitle = seoTitle; }
    public String getSeoKeywords() { return seoKeywords; }
    public void setSeoKeywords(String seoKeywords) { this.seoKeywords = seoKeywords; }
    public String getSeoDescription() { return seoDescription; }
    public void setSeoDescription(String seoDescription) { this.seoDescription = seoDescription; }
    public String getSellingPoints() { return sellingPoints; }
    public void setSellingPoints(String sellingPoints) { this.sellingPoints = sellingPoints; }
    public String getSpecTable() { return specTable; }
    public void setSpecTable(String specTable) { this.specTable = specTable; }
    public String getGallery() { return gallery; }
    public void setGallery(String gallery) { this.gallery = gallery; }
    public String getProcessSteps() { return processSteps; }
    public void setProcessSteps(String processSteps) { this.processSteps = processSteps; }
    public String getFormat() { return format; }
    public void setFormat(String format) { this.format = format; }
    public String getContentMd() { return contentMd; }
    public void setContentMd(String contentMd) { this.contentMd = contentMd; }
    public Object getTagIds() { return tagIds; }
    public void setTagIds(Object tagIds) { this.tagIds = tagIds; }
}
