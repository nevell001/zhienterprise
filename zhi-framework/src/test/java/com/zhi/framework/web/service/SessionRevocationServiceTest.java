package com.zhi.framework.web.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.zhi.system.mapper.SysUserMapper;

/**
 * 权限快照吊销。
 *
 * <p>背景（真实缺陷）：角色编辑后控制器只刷新**操作者自己**的会话，其余在线用户的
 * {@code login_tokens:*} 仍带着旧权限集合，而 {@code TokenService.verifyToken} 每次请求都会
 * 续期 TTL —— 收权对他们完全无效，只有改密/删号才会踢人。</p>
 */
class SessionRevocationServiceTest
{
    private SysUserMapper userMapper;
    private TokenService tokenService;
    private SessionRevocationService service;

    @BeforeEach
    void setUp()
    {
        userMapper = mock(SysUserMapper.class);
        tokenService = mock(TokenService.class);
        service = new SessionRevocationService();
        ReflectionTestUtils.setField(service, "userMapper", userMapper);
        ReflectionTestUtils.setField(service, "tokenService", tokenService);
    }

    @Test
    void revokesEveryMemberExceptOperatorAndSuperAdmin()
    {
        // 1L 是超管（*:*:*，与角色无关），2L 是操作者本人（控制器会另行刷新，不该被踢下线）
        when(userMapper.selectUserIdsByRoleIds(new Long[] { 3L })).thenReturn(Arrays.asList(1L, 2L, 5L, 6L));
        when(tokenService.deleteLoginUserByUserId(5L)).thenReturn(2);
        when(tokenService.deleteLoginUserByUserId(6L)).thenReturn(1);

        int revoked = service.revokeByRoleIds(2L, 3L);

        assertEquals(3, revoked);
        verify(tokenService).deleteLoginUserByUserId(5L);
        verify(tokenService).deleteLoginUserByUserId(6L);
        verify(tokenService, never()).deleteLoginUserByUserId(1L);
        verify(tokenService, never()).deleteLoginUserByUserId(2L);
    }

    @Test
    void skipsQueryWhenNoRoleGiven()
    {
        assertEquals(0, service.revokeByRoleIds(2L, new Long[0]));
        assertEquals(0, service.revokeByRoleIds(2L, (Long[]) null));

        verify(userMapper, never()).selectUserIdsByRoleIds(any());
    }

    @Test
    void revokesExplicitUserListIgnoringNullsAndAdmin()
    {
        when(tokenService.deleteLoginUserByUserId(7L)).thenReturn(1);

        int revoked = service.revokeByUserIds(Arrays.asList(1L, null, 7L, 7L));

        assertEquals(1, revoked);
        verify(tokenService).deleteLoginUserByUserId(7L);
        verify(tokenService, never()).deleteLoginUserByUserId(1L);
    }

    @Test
    void emptyUserCollectionIsNoOp()
    {
        assertEquals(0, service.revokeByUserIds(List.of()));
        assertEquals(0, service.revokeByUserIds(null));

        verify(tokenService, never()).deleteLoginUserByUserId(any());
    }
}
