package com.zhi.framework.web.service;

import com.zhi.system.service.ISysConfigService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 登录前置校验只应做输入上限保护；口令下限是「设置新口令」的策略。
 * 若把下限放在验密之前，升级前使用 5–7 位口令的存量账号会永远无法登录。
 */
class SysLoginServicePreCheckTest
{
    @Test
    void legacyShortPasswordStillReachesAuthentication()
    {
        SysLoginService service = new SysLoginService();
        ISysConfigService configService = mock(ISysConfigService.class);
        when(configService.selectConfigByKey("sys.login.blackIPList")).thenReturn(null);
        ReflectionTestUtils.setField(service, "configService", configService);

        assertDoesNotThrow(() -> service.loginPreCheck("alice", "abc12"));
    }
}
