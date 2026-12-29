package com.zhi.web.controller.site.dto;

/**
 * 本人评论编辑请求体：只允许改内容。
 */
public class CommentUpdateBody
{
    private String content;

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
}
