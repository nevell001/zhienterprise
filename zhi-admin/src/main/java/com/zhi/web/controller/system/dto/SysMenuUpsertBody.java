package com.zhi.web.controller.system.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 新增/修改菜单的请求体（字段白名单）。
 *
 * <p>visible/perms/status 等属于管理员在菜单表单中可编辑的字段，保留；
 * parentName/children 为查询结果字段，服务端会重新装配，不接收。</p>
 */
public class SysMenuUpsertBody
{
    private Long menuId;
    private Long parentId;
    @NotBlank(message = "菜单名称不能为空")
    @Size(min = 0, max = 50, message = "菜单名称长度不能超过50个字符")
    private String menuName;
    @NotNull(message = "显示顺序不能为空")
    private Integer orderNum;
    @Size(min = 0, max = 200, message = "路由地址不能超过200个字符")
    private String path;
    @Size(min = 0, max = 200, message = "组件路径不能超过255个字符")
    private String component;
    private String query;
    private String routeName;
    private String isFrame;
    private String isCache;
    @NotBlank(message = "菜单类型不能为空")
    private String menuType;
    private String visible;
    private String status;
    @Size(min = 0, max = 100, message = "权限标识长度不能超过100个字符")
    private String perms;
    private String icon;
    private String remark;

    public Long getMenuId() { return menuId; }
    public void setMenuId(Long menuId) { this.menuId = menuId; }
    public Long getParentId() { return parentId; }
    public void setParentId(Long parentId) { this.parentId = parentId; }
    public String getMenuName() { return menuName; }
    public void setMenuName(String menuName) { this.menuName = menuName; }
    public Integer getOrderNum() { return orderNum; }
    public void setOrderNum(Integer orderNum) { this.orderNum = orderNum; }
    public String getPath() { return path; }
    public void setPath(String path) { this.path = path; }
    public String getComponent() { return component; }
    public void setComponent(String component) { this.component = component; }
    public String getQuery() { return query; }
    public void setQuery(String query) { this.query = query; }
    public String getRouteName() { return routeName; }
    public void setRouteName(String routeName) { this.routeName = routeName; }
    public String getIsFrame() { return isFrame; }
    public void setIsFrame(String isFrame) { this.isFrame = isFrame; }
    public String getIsCache() { return isCache; }
    public void setIsCache(String isCache) { this.isCache = isCache; }
    public String getMenuType() { return menuType; }
    public void setMenuType(String menuType) { this.menuType = menuType; }
    public String getVisible() { return visible; }
    public void setVisible(String visible) { this.visible = visible; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getPerms() { return perms; }
    public void setPerms(String perms) { this.perms = perms; }
    public String getIcon() { return icon; }
    public void setIcon(String icon) { this.icon = icon; }
    public String getRemark() { return remark; }
    public void setRemark(String remark) { this.remark = remark; }
}
