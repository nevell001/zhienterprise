package com.zhi.quartz.controller.dto;

/**
 * 定时任务状态修改 / 立即执行的请求体（字段白名单）。
 */
public class SysJobActionBody
{
    private Long jobId;
    private String jobGroup;
    private String status;

    public Long getJobId() { return jobId; }
    public void setJobId(Long jobId) { this.jobId = jobId; }
    public String getJobGroup() { return jobGroup; }
    public void setJobGroup(String jobGroup) { this.jobGroup = jobGroup; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}
