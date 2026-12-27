package com.zhi.system.domain;

/**
 * 媒体引用扫描的「内容来源」行：一次取一批，交给内存做多文件名匹配，
 * 避免对每个上传文件分别执行多张表的全文 LIKE（N × 5 次全表扫描）。
 *
 * @author nevell
 */
public class MediaReferenceSource
{
    /** 引用类型：article/article_revision/page/setting/friend_link/user */
    private String referenceType;

    /** 引用记录主键 */
    private Long referenceId;

    /** 引用记录标题（文章标题/页面标题/设置键/友链名称/用户名） */
    private String referenceTitle;

    /** 参与引用匹配的文本（正文/封面/图集等字段拼接） */
    private String text;

    public String getReferenceType()
    {
        return referenceType;
    }

    public void setReferenceType(String referenceType)
    {
        this.referenceType = referenceType;
    }

    public Long getReferenceId()
    {
        return referenceId;
    }

    public void setReferenceId(Long referenceId)
    {
        this.referenceId = referenceId;
    }

    public String getReferenceTitle()
    {
        return referenceTitle;
    }

    public void setReferenceTitle(String referenceTitle)
    {
        this.referenceTitle = referenceTitle;
    }

    public String getText()
    {
        return text;
    }

    public void setText(String text)
    {
        this.text = text;
    }
}
