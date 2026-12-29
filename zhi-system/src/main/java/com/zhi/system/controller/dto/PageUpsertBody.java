package com.zhi.system.controller.dto;

import com.fasterxml.jackson.annotation.JsonFormat;

/**
 * 新增/修改页面的请求体（字段白名单）。
 */
public class PageUpsertBody
{
    private Long id;
    private String title;
    private String slug;
    private String summary;
    private String content;
    private String status;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private java.util.Date publishTime;
    private String showInNav;
    private Integer sort;
    private String seoTitle;
    private String seoKeywords;
    private String seoDescription;
    private String pageType;
    private String sections;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getSlug() { return slug; }
    public void setSlug(String slug) { this.slug = slug; }
    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public java.util.Date getPublishTime() { return publishTime; }
    public void setPublishTime(java.util.Date publishTime) { this.publishTime = publishTime; }
    public String getShowInNav() { return showInNav; }
    public void setShowInNav(String showInNav) { this.showInNav = showInNav; }
    public Integer getSort() { return sort; }
    public void setSort(Integer sort) { this.sort = sort; }
    public String getSeoTitle() { return seoTitle; }
    public void setSeoTitle(String seoTitle) { this.seoTitle = seoTitle; }
    public String getSeoKeywords() { return seoKeywords; }
    public void setSeoKeywords(String seoKeywords) { this.seoKeywords = seoKeywords; }
    public String getSeoDescription() { return seoDescription; }
    public void setSeoDescription(String seoDescription) { this.seoDescription = seoDescription; }
    public String getPageType() { return pageType; }
    public void setPageType(String pageType) { this.pageType = pageType; }
    public String getSections() { return sections; }
    public void setSections(String sections) { this.sections = sections; }
}
