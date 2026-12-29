package com.zhi.web.controller.system;

import java.util.List;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.zhi.common.annotation.Log;
import com.zhi.common.core.controller.BaseController;
import com.zhi.common.core.domain.AjaxResult;
import com.zhi.common.core.domain.entity.SysDept;
import com.zhi.common.core.domain.entity.SysRole;
import com.zhi.common.core.domain.entity.SysUser;
import com.zhi.common.core.domain.model.LoginUser;
import com.zhi.common.core.page.TableDataInfo;
import com.zhi.common.enums.BusinessType;
import com.zhi.common.utils.StringUtils;
import com.zhi.common.utils.poi.ExcelUtil;
import com.zhi.framework.web.service.SysPermissionService;
import com.zhi.framework.web.service.SessionRevocationService;
import com.zhi.framework.web.service.TokenService;
import com.zhi.system.domain.SysUserRole;
import com.zhi.system.service.ISysDeptService;
import com.zhi.system.service.ISysRoleService;
import com.zhi.system.service.ISysUserService;
import com.zhi.web.controller.system.dto.SysRoleAuthUserBody;
import com.zhi.web.controller.system.dto.SysRoleUpsertBody;

/**
 * 角色信息
 * 
 * @author ruoyi
 */
@RestController
@RequestMapping("/system/role")
public class SysRoleController extends BaseController
{
    @Autowired
    private ISysRoleService roleService;

    @Autowired
    private TokenService tokenService;

    @Autowired
    private SysPermissionService permissionService;

    @Autowired
    private SessionRevocationService sessionRevocation;

    @Autowired
    private ISysUserService userService;

    @Autowired
    private ISysDeptService deptService;

    @PreAuthorize("@ss.hasPermi('system:role:list')")
    @GetMapping("/list")
    public TableDataInfo list(SysRole role)
    {
        startPage();
        List<SysRole> list = roleService.selectRoleList(role);
        return getDataTable(list);
    }

    @Log(title = "角色管理", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('system:role:export')")
    @PostMapping("/export")
    public void export(HttpServletResponse response, SysRole role)
    {
        List<SysRole> list = roleService.selectRoleList(role);
        ExcelUtil<SysRole> util = new ExcelUtil<SysRole>(SysRole.class);
        util.exportExcel(response, list, "角色数据");
    }

    /**
     * 根据角色编号获取详细信息
     */
    @PreAuthorize("@ss.hasPermi('system:role:query')")
    @GetMapping(value = "/{roleId}")
    public AjaxResult getInfo(@PathVariable("roleId") Long roleId)
    {
        roleService.checkRoleDataScope(roleId);
        return success(roleService.selectRoleById(roleId));
    }

    /**
     * 新增角色
     */
    @PreAuthorize("@ss.hasPermi('system:role:add')")
    @Log(title = "角色管理", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@Validated @RequestBody SysRoleUpsertBody body)
    {
        SysRole role = toRole(body);
        if (!roleService.checkRoleNameUnique(role))
        {
            return error("新增角色'" + role.getRoleName() + "'失败，角色名称已存在");
        }
        else if (!roleService.checkRoleKeyUnique(role))
        {
            return error("新增角色'" + role.getRoleName() + "'失败，角色权限已存在");
        }
        role.setCreateBy(getUsername());
        return toAjax(roleService.insertRole(role));

    }

    /**
     * 修改保存角色
     */
    @PreAuthorize("@ss.hasPermi('system:role:edit')")
    @Log(title = "角色管理", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody SysRoleUpsertBody body)
    {
        SysRole role = toRole(body);
        // roleService.checkRoleAllowed(role); // 允许修改超级管理员角色
        roleService.checkRoleDataScope(role.getRoleId());
        if (!roleService.checkRoleNameUnique(role))
        {
            return error("修改角色'" + role.getRoleName() + "'失败，角色名称已存在");
        }
        else if (!roleService.checkRoleKeyUnique(role))
        {
            return error("修改角色'" + role.getRoleName() + "'失败，角色权限已存在");
        }
        role.setUpdateBy(getUsername());

        if (roleService.updateRole(role) > 0)
        {
            // 先吊销该角色下其它用户的在线会话：权限快照存在 Redis 且每次请求都会续期，
            // 只刷新操作者自己的话，被收权的人可以一直带着旧权限继续读数据（实测除改密/删号外
            // 没有任何入口会让他们的会话失效）。
            sessionRevocation.revokeByRoleIds(getUserId(), role.getRoleId());
            // 更新缓存用户权限（操作者本人不踢下线，改完立刻生效）
            LoginUser loginUser = getLoginUser();
            if (StringUtils.isNotNull(loginUser.getUser()) && !loginUser.getUser().isAdmin())
            {
                loginUser.setUser(userService.selectUserByUserName(loginUser.getUser().getUserName()));
                loginUser.setPermissions(permissionService.getMenuPermission(loginUser.getUser()));
                tokenService.setLoginUser(loginUser);
            }
            return success();
        }
        return error("修改角色'" + role.getRoleName() + "'失败，请联系管理员");
    }

    /**
     * 修改保存数据权限
     */
    @PreAuthorize("@ss.hasPermi('system:role:edit')")
    @Log(title = "角色管理", businessType = BusinessType.UPDATE)
    @PutMapping("/dataScope")
    public AjaxResult dataScope(@RequestBody SysRoleUpsertBody body)
    {
        SysRole role = toRole(body);
        // roleService.checkRoleAllowed(role); // 允许修改超级管理员角色
        roleService.checkRoleDataScope(role.getRoleId());
        int rows = roleService.authDataScope(role);
        // 数据范围变化等价于权限变化：不吊销就会出现在册用户仍看到旧范围的数据
        sessionRevocation.revokeByRoleIds(getUserId(), role.getRoleId());
        return toAjax(rows);
    }

    /**
     * 状态修改
     */
    @PreAuthorize("@ss.hasPermi('system:role:edit')")
    @Log(title = "角色管理", businessType = BusinessType.UPDATE)
    @PutMapping("/changeStatus")
    public AjaxResult changeStatus(@RequestBody SysRoleUpsertBody body)
    {
        SysRole role = toRole(body);
        // roleService.checkRoleAllowed(role); // 允许修改超级管理员角色
        roleService.checkRoleDataScope(role.getRoleId());
        role.setUpdateBy(getUsername());
        int rows = roleService.updateRoleStatus(role);
        // 停用角色后其成员必须立刻失去该角色带来的权限，而不是等下次登录
        sessionRevocation.revokeByRoleIds(getUserId(), role.getRoleId());
        return toAjax(rows);
    }

    /**
     * 删除角色
     */
    @PreAuthorize("@ss.hasPermi('system:role:remove')")
    @Log(title = "角色管理", businessType = BusinessType.DELETE)
    @DeleteMapping("/{roleIds}")
    public AjaxResult remove(@PathVariable("roleIds") Long[] roleIds)
    {
        int rows = roleService.deleteRoleByIds(roleIds);
        sessionRevocation.revokeByRoleIds(getUserId(), roleIds);
        return toAjax(rows);
    }

    /**
     * 获取角色选择框列表
     */
    @PreAuthorize("@ss.hasPermi('system:role:query')")
    @GetMapping("/optionselect")
    public AjaxResult optionselect()
    {
        return success(roleService.selectRoleAll());
    }

    /**
     * 查询已分配用户角色列表
     */
    @PreAuthorize("@ss.hasPermi('system:role:list')")
    @GetMapping("/authUser/allocatedList")
    public TableDataInfo allocatedList(SysUser user)
    {
        startPage();
        List<SysUser> list = userService.selectAllocatedList(user);
        return getDataTable(list);
    }

    /**
     * 查询未分配用户角色列表
     */
    @PreAuthorize("@ss.hasPermi('system:role:list')")
    @GetMapping("/authUser/unallocatedList")
    public TableDataInfo unallocatedList(SysUser user)
    {
        startPage();
        List<SysUser> list = userService.selectUnallocatedList(user);
        return getDataTable(list);
    }

    /**
     * 取消授权用户
     */
    @PreAuthorize("@ss.hasPermi('system:role:edit')")
    @Log(title = "角色管理", businessType = BusinessType.GRANT)
    @PutMapping("/authUser/cancel")
    public AjaxResult cancelAuthUser(@RequestBody SysRoleAuthUserBody body)
    {
        SysUserRole userRole = new SysUserRole();
        userRole.setUserId(body.getUserId());
        userRole.setRoleId(body.getRoleId());
        int rows = roleService.deleteAuthUser(userRole);
        sessionRevocation.revokeByUserIds(List.of(userRole.getUserId()));
        return toAjax(rows);
    }

    /**
     * 批量取消授权用户
     */
    @PreAuthorize("@ss.hasPermi('system:role:edit')")
    @Log(title = "角色管理", businessType = BusinessType.GRANT)
    @PutMapping("/authUser/cancelAll")
    public AjaxResult cancelAuthUserAll(Long roleId, Long[] userIds)
    {
        int rows = roleService.deleteAuthUsers(roleId, userIds);
        sessionRevocation.revokeByUserIds(userIds == null ? List.of() : List.of(userIds));
        return toAjax(rows);
    }

    /**
     * 批量选择用户授权
     */
    @PreAuthorize("@ss.hasPermi('system:role:edit')")
    @Log(title = "角色管理", businessType = BusinessType.GRANT)
    @PutMapping("/authUser/selectAll")
    public AjaxResult selectAuthUserAll(Long roleId, Long[] userIds)
    {
        roleService.checkRoleDataScope(roleId);
        int rows = roleService.insertAuthUsers(roleId, userIds);
        // 加权同样要刷新快照，否则对方以为自己仍没有该权限
        sessionRevocation.revokeByUserIds(userIds == null ? List.of() : List.of(userIds));
        return toAjax(rows);
    }

    /**
     * 获取对应角色部门树列表
     */
    @PreAuthorize("@ss.hasPermi('system:role:query')")
    @GetMapping(value = "/deptTree/{roleId}")
    public AjaxResult deptTree(@PathVariable("roleId") Long roleId)
    {
        AjaxResult ajax = AjaxResult.success();
        ajax.put("checkedKeys", deptService.selectDeptListByRoleId(roleId));
        ajax.put("depts", deptService.selectDeptTreeList(new SysDept()));
        return ajax;
    }

    /** 白名单 DTO → SysRole */
    private SysRole toRole(SysRoleUpsertBody body)
    {
        SysRole role = new SysRole();
        role.setRoleId(body.getRoleId());
        role.setRoleName(body.getRoleName());
        role.setRoleKey(body.getRoleKey());
        role.setRoleSort(body.getRoleSort());
        role.setDataScope(body.getDataScope());
        role.setMenuCheckStrictly(body.isMenuCheckStrictly());
        role.setDeptCheckStrictly(body.isDeptCheckStrictly());
        role.setStatus(body.getStatus());
        role.setMenuIds(body.getMenuIds());
        role.setDeptIds(body.getDeptIds());
        role.setRemark(body.getRemark());
        return role;
    }
}
