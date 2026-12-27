package com.zhi.system.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Param;

import com.zhi.system.domain.EmailLog;

/**
 * 邮件发送日志Mapper接口
 *
 * @author nevell
 * @date 2026-12-27
 */
public interface EmailLogMapper
{
    /** 记录一次发送（成功或失败） */
    public int insertEmailLog(EmailLog emailLog);

    /** 查询可重试的失败通知邮件（status=0 且 template=notify 且 retry_count < maxRetry） */
    public List<EmailLog> selectRetryableNotifyLogs(@Param("maxRetry") int maxRetry);

    /** 重试后回写结果 */
    public int updateRetryResult(@Param("id") Long id, @Param("status") String status,
            @Param("error") String error, @Param("retryCount") int retryCount);
}
