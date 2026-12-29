package com.zhi.system.controller.dto;

/**
 * 新增/修改标签的请求体（字段白名单）。
 */
public class TagUpsertBody
{
    private Long id;
    private String name;
    private String description;
    private String color;
    private String icon;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getColor() { return color; }
    public void setColor(String color) { this.color = color; }
    public String getIcon() { return icon; }
    public void setIcon(String icon) { this.icon = icon; }
}
