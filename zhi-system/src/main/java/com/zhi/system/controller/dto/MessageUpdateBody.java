package com.zhi.system.controller.dto;

/**
 * 后台留言/线索写操作请求体（字段白名单）。
 *
 * <p>覆盖 edit（content/status）、handle（handleStatus/handleNote）、reply（replyContent）。
 * 原先直接绑定 {@code Message} 实体，客户端可提交 userId/ip/userAgent/replyBy/replyTime 等
 * 服务端字段；换 DTO 后这些字段在反序列化层即被忽略。</p>
 */
public class MessageUpdateBody
{
    private Long id;
    private String content;
    private String status;
    private String handleStatus;
    private String handleNote;
    private String replyContent;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getHandleStatus() { return handleStatus; }
    public void setHandleStatus(String handleStatus) { this.handleStatus = handleStatus; }
    public String getHandleNote() { return handleNote; }
    public void setHandleNote(String handleNote) { this.handleNote = handleNote; }
    public String getReplyContent() { return replyContent; }
    public void setReplyContent(String replyContent) { this.replyContent = replyContent; }
}
