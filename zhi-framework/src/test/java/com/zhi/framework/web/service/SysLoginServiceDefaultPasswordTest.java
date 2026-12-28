package com.zhi.framework.web.service;

import java.util.Collections;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import com.zhi.common.cache.UnifiedCacheManager;
import com.zhi.common.core.domain.entity.SysUser;
import com.zhi.common.core.domain.model.LoginUser;
import com.zhi.framework.testsupport.SpringContextStub;
import com.zhi.system.service.ISysConfigService;
import com.zhi.system.service.ISysUserService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 默认管理员口令登录的强制改密标记。
 */
class SysLoginServiceDefaultPasswordTest
{
    private SysLoginService service;
    private TokenService tokenService;
    private LoginUser loginUser;

    @BeforeEach
    void setUp()
    {
        SpringContextStub.install();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));

        tokenService = mock(TokenService.class);
        AuthenticationManager authenticationManager = mock(AuthenticationManager.class);
        ISysUserService userService = mock(ISysUserService.class);
        ISysConfigService configService = mock(ISysConfigService.class);

        SysUser user = new SysUser();
        user.setUserId(1L);
        user.setUserName("admin");
        loginUser = new LoginUser(1L, 1L, user, Collections.emptySet());
        Authentication authentication = new UsernamePasswordAuthenticationToken(loginUser, null,
            Collections.emptyList());

        when(configService.selectCaptchaEnabled()).thenReturn(false);
        when(configService.selectConfigByKey("sys.login.blackIPList")).thenReturn(null);
        when(authenticationManager.authenticate(any())).thenReturn(authentication);
        when(tokenService.createToken(any(LoginUser.class), anyBoolean())).thenReturn("jwt-token");
        when(userService.updateUserProfile(any())).thenReturn(1);

        service = new SysLoginService();
        ReflectionTestUtils.setField(service, "tokenService", tokenService);
        ReflectionTestUtils.setField(service, "authenticationManager", authenticationManager);
        ReflectionTestUtils.setField(service, "userService", userService);
        ReflectionTestUtils.setField(service, "configService", configService);
        ReflectionTestUtils.setField(service, "unifiedCacheManager", mock(UnifiedCacheManager.class));
    }

    @AfterEach
    void tearDown()
    {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void loginWithDefaultPasswordMarksSessionForForcedChange()
    {
        service.login("admin", "admin123", null, null, false);

        assertThat(loginUser.isMustChangePassword()).isTrue();
    }

    @Test
    void loginWithChangedPasswordDoesNotRequireForcedChange()
    {
        service.login("admin", "NewPass2026", null, null, false);

        assertThat(loginUser.isMustChangePassword()).isFalse();
    }
}
