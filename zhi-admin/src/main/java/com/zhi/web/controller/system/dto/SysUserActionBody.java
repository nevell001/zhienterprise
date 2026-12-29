package com.zhi.web.controller.system.dto;

/**
 * 后台重置用户密码 / 修改用户状态的请求体（字段白名单）。
 */
public class SysUserActionBody
{
    private Long userId;
    private String password;
    private String status;

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}
