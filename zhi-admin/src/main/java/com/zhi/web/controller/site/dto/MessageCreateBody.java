package com.zhi.web.controller.site.dto;

/**
 * 留言/咨询提交请求体（字段白名单）。
 */
public class MessageCreateBody
{
    private String nickname;
    private String email;
    private String website;
    private String content;
    private String code;
    private String uuid;

    public String getNickname() { return nickname; }
    public void setNickname(String nickname) { this.nickname = nickname; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getWebsite() { return website; }
    public void setWebsite(String website) { this.website = website; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getUuid() { return uuid; }
    public void setUuid(String uuid) { this.uuid = uuid; }
}
