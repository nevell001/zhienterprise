package com.zhi.system.controller.dto;

/**
 * 后台新增/修改友情链接的请求体（字段白名单）。
 *
 * <p>email 为友链申请时提交的申请人邮箱、code/uuid 为前台申请验证码，均不属于后台
 * 友链表单字段；delFlag/createBy 等服务端字段也不接收。</p>
 */
public class FriendLinkUpsertBody
{
    private Long id;
    private String name;
    private String url;
    private String logo;
    private String description;
    private Integer sort;
    private String status;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }
    public String getLogo() { return logo; }
    public void setLogo(String logo) { this.logo = logo; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public Integer getSort() { return sort; }
    public void setSort(Integer sort) { this.sort = sort; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}
