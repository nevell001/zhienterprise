package com.zhi.system.domain;

import java.io.Serializable;
import java.util.Date;

/**
 * 邮件发送日志（zhi_email_log）
 *
 * <p>记录每封邮件的发送结果：验证码邮件只记录不重试（验证码有时效性），
 * 通知类邮件（template=notify）失败后由定时任务重试（上限见重试任务）。</p>
 */
public class EmailLog implements Serializable
{
    private static final long serialVersionUID = 1L;

    public static final String TEMPLATE_VERIFY_CODE = "verify_code";

    public static final String TEMPLATE_NOTIFY = "notify";

    public static final String STATUS_FAILED = "0";

    public static final String STATUS_SUCCESS = "1";

    /** 重试任务已认领、正在发送（多实例抢占与崩溃后超时恢复用） */
    public static final String STATUS_SENDING = "2";

    private Long id;

    /** 收件邮箱 */
    private String recipient;

    /** 邮件主题 */
    private String subject;

    /** 邮件正文（重试时按此重发） */
    private String content;

    /** 邮件类型（verify_code / notify） */
    private String template;

    /** 发送状态（0失败 1成功） */
    private String status;

    /** 失败原因 */
    private String error;

    /** 重试次数 */
    private Integer retryCount;

    /** 成功发送时间 */
    private Date sendTime;

    /** 创建时间 */
    private Date createTime;

    public Long getId()
    {
        return id;
    }

    public void setId(Long id)
    {
        this.id = id;
    }

    public String getRecipient()
    {
        return recipient;
    }

    public void setRecipient(String recipient)
    {
        this.recipient = recipient;
    }

    public String getSubject()
    {
        return subject;
    }

    public void setSubject(String subject)
    {
        this.subject = subject;
    }

    public String getContent()
    {
        return content;
    }

    public void setContent(String content)
    {
        this.content = content;
    }

    public String getTemplate()
    {
        return template;
    }

    public void setTemplate(String template)
    {
        this.template = template;
    }

    public String getStatus()
    {
        return status;
    }

    public void setStatus(String status)
    {
        this.status = status;
    }

    public String getError()
    {
        return error;
    }

    public void setError(String error)
    {
        this.error = error;
    }

    public Integer getRetryCount()
    {
        return retryCount;
    }

    public void setRetryCount(Integer retryCount)
    {
        this.retryCount = retryCount;
    }

    public Date getSendTime()
    {
        return sendTime;
    }

    public void setSendTime(Date sendTime)
    {
        this.sendTime = sendTime;
    }

    public Date getCreateTime()
    {
        return createTime;
    }

    public void setCreateTime(Date createTime)
    {
        this.createTime = createTime;
    }
}
