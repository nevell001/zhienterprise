package com.zhi.config;

import com.zhi.common.constant.UserConstants;
import com.zhi.common.core.domain.entity.SysUser;
import com.zhi.common.utils.SecurityUtils;
import com.zhi.system.service.ISysUserService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 管理员初始口令：只对锁定占位账户生效，必须符合密码策略。
 */
@ExtendWith(MockitoExtension.class)
class AdminInitialPasswordInitializerTest
{
    @Mock
    private ISysUserService userService;

    private static SysUser admin(String password)
    {
        SysUser user = new SysUser();
        user.setUserId(1L);
        user.setUserName("admin");
        user.setPassword(password);
        return user;
    }

    @Test
    @DisplayName("锁定占位账户 + 合法环境变量：写入 BCrypt 哈希")
    void initializesLockedAdminPassword()
    {
        when(userService.selectUserById(1L)).thenReturn(admin(UserConstants.INITIAL_ADMIN_PASSWORD_PLACEHOLDER));
        when(userService.resetUserPwd(eq(1L), anyString())).thenReturn(1);

        new AdminInitialPasswordInitializer(userService, "InitAdmin2026!").afterPropertiesSet();

        ArgumentCaptor<String> encoded = ArgumentCaptor.forClass(String.class);
        verify(userService).resetUserPwd(eq(1L), encoded.capture());
        assertTrue(SecurityUtils.matchesPassword("InitAdmin2026!", encoded.getValue()));
        assertNotEquals("InitAdmin2026!", encoded.getValue());
    }

    @Test
    @DisplayName("未设置环境变量时不写入任何可用口令")
    void missingEnvLeavesAdminLocked()
    {
        when(userService.selectUserById(1L)).thenReturn(admin(UserConstants.INITIAL_ADMIN_PASSWORD_PLACEHOLDER));

        assertDoesNotThrow(() -> new AdminInitialPasswordInitializer(userService, "").afterPropertiesSet());

        verify(userService, never()).resetUserPwd(eq(1L), anyString());
    }

    @Test
    @DisplayName("环境变量不符合密码策略时启动失败且不写库")
    void rejectsWeakInitialPassword()
    {
        when(userService.selectUserById(1L)).thenReturn(admin(UserConstants.INITIAL_ADMIN_PASSWORD_PLACEHOLDER));

        IllegalStateException error = assertThrows(IllegalStateException.class,
            () -> new AdminInitialPasswordInitializer(userService, "admin123").afterPropertiesSet());

        assertTrue(error.getMessage().contains("INIT_ADMIN_PASSWORD 不符合密码策略"));
        verify(userService, never()).resetUserPwd(eq(1L), anyString());
    }

    @Test
    @DisplayName("已有管理员口令时忽略环境变量，不覆盖现有密码")
    void doesNotOverwriteExistingPassword()
    {
        when(userService.selectUserById(1L)).thenReturn(admin(SecurityUtils.encryptPassword("ExistingPass1!")));

        assertDoesNotThrow(() -> new AdminInitialPasswordInitializer(userService, "InitAdmin2026!").afterPropertiesSet());

        verify(userService, never()).resetUserPwd(eq(1L), anyString());
    }

    @Test
    @DisplayName("管理员账号不存在时仅记录并跳过")
    void missingAdminIsSkipped()
    {
        when(userService.selectUserById(1L)).thenReturn(null);

        assertDoesNotThrow(() -> new AdminInitialPasswordInitializer(userService, "InitAdmin2026!").afterPropertiesSet());

        verify(userService, never()).resetUserPwd(eq(1L), anyString());
    }

    @Test
    @DisplayName("SQL 种子不再写入可用的固定管理员口令哈希")
    void sqlSeedDoesNotContainUsableAdminHash() throws Exception
    {
        String sql = Files.readString(Path.of("../sql/00_init_database.sql"));
        String adminSeed = Arrays.stream(sql.split("\\R"))
            .filter(line -> line.startsWith("INSERT IGNORE INTO sys_user VALUES(1,"))
            .findFirst()
            .orElseThrow(() -> new AssertionError("找不到 admin 的 sys_user 种子行"));

        assertTrue(adminSeed.contains("'" + UserConstants.INITIAL_ADMIN_PASSWORD_PLACEHOLDER + "'"));
        assertFalse(adminSeed.contains("$2a$10$7JB720yubVSZvUI0rEqK/"));
    }
}
