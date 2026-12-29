package com.zhi.system.controller.dto;

/**
 * 后台新增/修改站点导航项的请求体（字段白名单）。
 *
 * <p>children 仅用于查询结果装配树形结构，不接收；createBy/updateBy 由控制器写入。</p>
 */
public class SiteNavItemUpsertBody
{
    private Long id;
    private String location;
    private Long parentId;
    private String label;
    private String linkType;
    private String linkValue;
    private Integer sort;
    private Integer visible;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getLocation() { return location; }
    public void setLocation(String location) { this.location = location; }
    public Long getParentId() { return parentId; }
    public void setParentId(Long parentId) { this.parentId = parentId; }
    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }
    public String getLinkType() { return linkType; }
    public void setLinkType(String linkType) { this.linkType = linkType; }
    public String getLinkValue() { return linkValue; }
    public void setLinkValue(String linkValue) { this.linkValue = linkValue; }
    public Integer getSort() { return sort; }
    public void setSort(Integer sort) { this.sort = sort; }
    public Integer getVisible() { return visible; }
    public void setVisible(Integer visible) { this.visible = visible; }
}
