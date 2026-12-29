package com.zhi.web.controller.system.dto;

/**
 * 角色取消授权用户的请求体（字段白名单）。
 */
public class SysRoleAuthUserBody
{
    private Long userId;
    private Long roleId;

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public Long getRoleId() { return roleId; }
    public void setRoleId(Long roleId) { this.roleId = roleId; }
}
