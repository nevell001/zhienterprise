package com.zhi.web.controller.system;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import com.zhi.common.core.domain.entity.SysRole;
import com.zhi.common.core.domain.entity.SysUser;
import com.zhi.common.core.domain.model.LoginUser;
import com.zhi.framework.web.service.SessionRevocationService;
import com.zhi.framework.web.service.SysPermissionService;
import com.zhi.framework.web.service.TokenService;
import com.zhi.system.domain.SysUserRole;
import com.zhi.system.service.ISysDeptService;
import com.zhi.system.service.ISysRoleService;
import com.zhi.system.service.ISysUserService;
import com.zhi.web.controller.system.dto.SysRoleAuthUserBody;
import com.zhi.web.controller.system.dto.SysRoleUpsertBody;

/**
 * 角色管理各处权限变更都必须吊销在线会话。
 *
 * <p>只修一处（比如 edit）是不够的：数据范围、停用角色、删除角色、
 * 单个/批量取消授权同样会改变「当前在线用户能读到什么」。</p>
 */
class SysRoleControllerSessionRevocationTest
{
    private SysRoleController controller;
    private ISysRoleService roleService;
    private SessionRevocationService sessionRevocation;

    @BeforeEach
    void setUp()
    {
        controller = new SysRoleController();
        roleService = mock(ISysRoleService.class);
        sessionRevocation = mock(SessionRevocationService.class);
        ReflectionTestUtils.setField(controller, "roleService", roleService);
        ReflectionTestUtils.setField(controller, "tokenService", mock(TokenService.class));
        ReflectionTestUtils.setField(controller, "permissionService", mock(SysPermissionService.class));
        ReflectionTestUtils.setField(controller, "userService", mock(ISysUserService.class));
        ReflectionTestUtils.setField(controller, "deptService", mock(ISysDeptService.class));
        ReflectionTestUtils.setField(controller, "sessionRevocation", sessionRevocation);

        // 操作者是普通后台账号（非超管），便于观察「本人不被踢、他人被踢」的分支
        SysUser operator = new SysUser();
        operator.setUserId(2L);
        operator.setUserName("editor");
        LoginUser loginUser = new LoginUser(2L, 2L, operator, Collections.emptySet());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(loginUser, null, Collections.emptyList()));
    }

    @AfterEach
    void tearDown()
    {
        SecurityContextHolder.clearContext();
    }

    private SysRoleUpsertBody role()
    {
        SysRoleUpsertBody role = new SysRoleUpsertBody();
        role.setRoleId(3L);
        role.setRoleName("编辑");
        role.setRoleKey("editor");
        return role;
    }

    @Test
    void editRevokesOtherMembersAfterUpdatingRole()
    {
        when(roleService.checkRoleNameUnique(any(SysRole.class))).thenReturn(true);
        when(roleService.checkRoleKeyUnique(any(SysRole.class))).thenReturn(true);
        when(roleService.updateRole(any(SysRole.class))).thenReturn(1);

        controller.edit(role());

        verify(sessionRevocation).revokeByRoleIds(2L, 3L);
    }

    @Test
    void failedRoleUpdateDoesNotRevokeAnyone()
    {
        when(roleService.checkRoleNameUnique(any(SysRole.class))).thenReturn(true);
        when(roleService.checkRoleKeyUnique(any(SysRole.class))).thenReturn(true);
        when(roleService.updateRole(any(SysRole.class))).thenReturn(0);

        controller.edit(role());

        verify(sessionRevocation, never()).revokeByRoleIds(anyLong(), any());
    }

    @Test
    void dataScopeChangeRevokesMembers()
    {
        controller.dataScope(role());

        verify(sessionRevocation).revokeByRoleIds(2L, 3L);
    }

    @Test
    void statusChangeRevokesMembers()
    {
        when(roleService.updateRoleStatus(any(SysRole.class))).thenReturn(1);

        controller.changeStatus(role());

        verify(sessionRevocation).revokeByRoleIds(2L, 3L);
    }

    @Test
    void removeRevokesMembersOfRemovedRoles()
    {
        when(roleService.deleteRoleByIds(new Long[] { 3L, 4L })).thenReturn(2);

        controller.remove(new Long[] { 3L, 4L });

        verify(sessionRevocation).revokeByRoleIds(2L, new Long[] { 3L, 4L });
    }

    @Test
    void singleAndBatchCancelAuthorizationRevokeAffectedUsers()
    {
        when(roleService.deleteAuthUser(any(SysUserRole.class))).thenReturn(1);
        when(roleService.deleteAuthUsers(anyLong(), any())).thenReturn(2);
        SysRoleAuthUserBody userRole = new SysRoleAuthUserBody();
        userRole.setUserId(9L);
        userRole.setRoleId(3L);

        controller.cancelAuthUser(userRole);
        controller.cancelAuthUserAll(3L, new Long[] { 9L, 10L });

        verify(sessionRevocation).revokeByUserIds(List.of(9L));
        verify(sessionRevocation).revokeByUserIds(List.of(9L, 10L));
    }

    @Test
    void batchGrantAlsoRevokesSoSnapshotRefreshes()
    {
        when(roleService.insertAuthUsers(anyLong(), any())).thenReturn(1);

        controller.selectAuthUserAll(3L, new Long[] { 11L });

        verify(sessionRevocation).revokeByUserIds(List.of(11L));
    }
}
