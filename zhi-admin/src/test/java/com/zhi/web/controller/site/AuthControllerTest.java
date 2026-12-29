package com.zhi.web.controller.site;

import com.zhi.common.constant.UserConstants;
import com.zhi.common.core.domain.AjaxResult;
import com.zhi.common.core.domain.entity.SysUser;
import com.zhi.framework.web.service.SiteUserService;
import com.zhi.framework.web.service.TokenService;
import com.zhi.system.mapper.SysUserMapper;
import com.zhi.system.service.IEmailService;
import com.zhi.system.service.ISysConfigService;
import com.zhi.system.service.ISysUserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 前台找回密码：重置成功后必须让该账号的既有会话失效。
 */
class AuthControllerTest
{
    private AuthController controller;
    private IEmailService emailService;
    private ISysUserService userService;
    private SysUserMapper userMapper;
    private TokenService tokenService;

    @BeforeEach
    void setUp()
    {
        controller = new AuthController();
        emailService = mock(IEmailService.class);
        userService = mock(ISysUserService.class);
        userMapper = mock(SysUserMapper.class);
        tokenService = mock(TokenService.class);
        ReflectionTestUtils.setField(controller, "siteUserService", mock(SiteUserService.class));
        ReflectionTestUtils.setField(controller, "emailService", emailService);
        ReflectionTestUtils.setField(controller, "userService", userService);
        ReflectionTestUtils.setField(controller, "userMapper", userMapper);
        ReflectionTestUtils.setField(controller, "configService", mock(ISysConfigService.class));
        ReflectionTestUtils.setField(controller, "tokenService", tokenService);
    }

    @Test
    void resetPasswordInvalidatesExistingSessions()
    {
        SysUser user = new SysUser();
        user.setUserId(9L);
        user.setUserType(UserConstants.USER_TYPE_SITE);
        when(emailService.verifyCode("owner@example.com", "123456", IEmailService.CODE_TYPE_RESET))
                .thenReturn(true);
        when(userMapper.checkEmailUnique("owner@example.com")).thenReturn(user);
        when(userService.resetUserPwd(eq(9L), anyString())).thenReturn(1);

        AjaxResult result = controller.resetPassword(Map.of(
                "email", "owner@example.com",
                "code", "123456",
                "newPassword", "NewPass1!",
                "confirmPassword", "NewPass1!"));

        assertThat(result.isSuccess()).isTrue();
        verify(tokenService).deleteLoginUserByUserId(9L);
    }

    @Test
    void failedResetKeepsSessions()
    {
        SysUser user = new SysUser();
        user.setUserId(9L);
        user.setUserType(UserConstants.USER_TYPE_SITE);
        when(emailService.verifyCode("owner@example.com", "123456", IEmailService.CODE_TYPE_RESET))
                .thenReturn(true);
        when(userMapper.checkEmailUnique("owner@example.com")).thenReturn(user);
        when(userService.resetUserPwd(eq(9L), anyString())).thenReturn(0);

        AjaxResult result = controller.resetPassword(Map.of(
                "email", "owner@example.com",
                "code", "123456",
                "newPassword", "NewPass1!",
                "confirmPassword", "NewPass1!"));

        assertThat(result.isSuccess()).isFalse();
        verify(tokenService, never()).deleteLoginUserByUserId(9L);
    }

    /**
     * 匿名重置只能覆盖前台注册用户。
     *
     * <p>这条链路唯一的凭据是「知道邮箱 + 收到 6 位验证码」，没有第二因子；命中后台账号（含超管）
     * 就等于把管理员权限交给邮箱被接管或验证码被猜到的人。dev 库里 {@code user_id=1 admin} 的
     * {@code user_type='00'} 且 email 非空，此前是可以被直接重置的。</p>
     */
    @Test
    void resetPasswordRefusesBackendAccount()
    {
        SysUser admin = new SysUser();
        admin.setUserId(1L);
        admin.setUserType(UserConstants.USER_TYPE_ADMIN);
        when(emailService.verifyCode("boss@example.com", "123456", IEmailService.CODE_TYPE_RESET))
                .thenReturn(true);
        when(userMapper.checkEmailUnique("boss@example.com")).thenReturn(admin);

        AjaxResult result = controller.resetPassword(Map.of(
                "email", "boss@example.com",
                "code", "123456",
                "newPassword", "NewPass1!",
                "confirmPassword", "NewPass1!"));

        assertThat(result.isSuccess()).isFalse();
        verify(userService, never()).resetUserPwd(eq(1L), anyString());
        verify(tokenService, never()).deleteLoginUserByUserId(1L);
    }

    /** 回执不得区分「没这个邮箱」与「这是管理员」，否则就是账号枚举接口。 */
    @Test
    void resetFailureMessagesDoNotRevealAccountExistenceOrKind()
    {
        when(emailService.verifyCode("any@example.com", "123456", IEmailService.CODE_TYPE_RESET))
                .thenReturn(true);

        // 邮箱不存在
        when(userMapper.checkEmailUnique("any@example.com")).thenReturn(null);
        AjaxResult unknown = controller.resetPassword(Map.of(
                "email", "any@example.com", "code", "123456",
                "newPassword", "NewPass1!", "confirmPassword", "NewPass1!"));

        // 邮箱是后台账号
        SysUser admin = new SysUser();
        admin.setUserId(1L);
        admin.setUserType(UserConstants.USER_TYPE_ADMIN);
        when(userMapper.checkEmailUnique("any@example.com")).thenReturn(admin);
        AjaxResult backend = controller.resetPassword(Map.of(
                "email", "any@example.com", "code", "123456",
                "newPassword", "NewPass1!", "confirmPassword", "NewPass1!"));

        String message = String.valueOf(unknown.get(AjaxResult.MSG_TAG));
        assertThat(message).doesNotContain("未注册");
        assertThat(String.valueOf(backend.get(AjaxResult.MSG_TAG))).isEqualTo(message);
    }

    /** 发送验证码同样不得暴露账号类型：对后台账号静默跳过，但回执一致。 */
    @Test
    void sendResetCodeSilentlySkipsBackendAccount()
    {
        SysUser admin = new SysUser();
        admin.setUserId(1L);
        admin.setUserType(UserConstants.USER_TYPE_ADMIN);
        when(userMapper.checkEmailUnique("boss@example.com")).thenReturn(admin);

        AjaxResult result = controller.sendResetCode(Map.of("email", "boss@example.com"),
                new MockHttpServletRequest());

        assertThat(result.isSuccess()).isTrue();
        verify(emailService, never()).sendResetCode(anyString(), anyString());
        assertThat(String.valueOf(result.get(AjaxResult.MSG_TAG))).doesNotContain("管理员");
    }

    @Test
    void sendResetCodeStillSendsForSiteAccount()
    {
        SysUser siteUser = new SysUser();
        siteUser.setUserId(9L);
        siteUser.setUserType(UserConstants.USER_TYPE_SITE);
        when(userMapper.checkEmailUnique("owner@example.com")).thenReturn(siteUser);
        when(emailService.sendResetCode(eq("owner@example.com"), anyString())).thenReturn(true);

        AjaxResult result = controller.sendResetCode(Map.of("email", "owner@example.com"),
                new MockHttpServletRequest());

        assertThat(result.isSuccess()).isTrue();
        verify(emailService).sendResetCode(eq("owner@example.com"), anyString());
    }
}
