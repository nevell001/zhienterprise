package com.zhi.web.controller.site.dto;

/**
 * 匿名/登录用户提交评论的请求体（字段白名单）。
 *
 * <p>此前接口直接绑定 {@code Comment} 持久化实体，客户端能提交实体上的所有字段
 * （如 userId、status、delFlag、createTime、updateBy），只能靠控制器逐个覆盖。
 * 这里只暴露公开表单真正需要的 5 个字段，其余字段在类型层面就传不进来。</p>
 */
public class CommentCreateBody
{
    private Long articleId;
    private Long parentId;
    private String nickname;
    private String email;
    private String content;

    public Long getArticleId()
    {
        return articleId;
    }

    public void setArticleId(Long articleId)
    {
        this.articleId = articleId;
    }

    public Long getParentId()
    {
        return parentId;
    }

    public void setParentId(Long parentId)
    {
        this.parentId = parentId;
    }

    public String getNickname()
    {
        return nickname;
    }

    public void setNickname(String nickname)
    {
        this.nickname = nickname;
    }

    public String getEmail()
    {
        return email;
    }

    public void setEmail(String email)
    {
        this.email = email;
    }

    public String getContent()
    {
        return content;
    }

    public void setContent(String content)
    {
        this.content = content;
    }
}
