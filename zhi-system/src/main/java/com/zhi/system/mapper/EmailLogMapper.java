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

    /** 查询可重试的失败通知邮件（status=0 或超时未回写的 status=2，且 retry_count < maxRetry） */
    public List<EmailLog> selectRetryableNotifyLogs(@Param("maxRetry") int maxRetry,
            @Param("limit") int limit);

    /**
     * 原子认领一封待重试邮件：只有把可重试行改成发送中并成功自增重试次数的实例才有权发送。
     *
     * @return 1=认领成功；0=被其它实例抢先认领或已超过上限
     */
    public int claimRetry(@Param("id") Long id, @Param("maxRetry") int maxRetry);

    /** 重试结束后回写结果（仅允许从“发送中”状态回写，避免覆盖别人的认领） */
    public int finishRetry(@Param("id") Long id, @Param("status") String status,
            @Param("error") String error);

    /** 清理指定天数之前的发送日志（含失败通知正文，避免 PII 无限期留存） */
    public int deleteLogsBefore(@Param("days") int days);
}
