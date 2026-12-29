package com.zhi.system.controller.dto;

/**
 * 后台新增/修改评论的请求体（字段白名单）。
 *
 * <p>只保留管理员表单实际可写、且 Mapper 会落库的字段；avatar/replyUserId/likeCount
 * 等为查询派生或计数服务端字段，不在请求体中接收。</p>
 */
public class CommentUpsertBody
{
    private Long id;
    private Long articleId;
    private Long userId;
    private String nickname;
    private String email;
    private String content;
    private Long parentId;
    private String status;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getArticleId() { return articleId; }
    public void setArticleId(Long articleId) { this.articleId = articleId; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public String getNickname() { return nickname; }
    public void setNickname(String nickname) { this.nickname = nickname; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public Long getParentId() { return parentId; }
    public void setParentId(Long parentId) { this.parentId = parentId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}
