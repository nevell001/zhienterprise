package com.zhi.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.zhi.common.exception.ServiceException;
import com.zhi.system.domain.FriendLink;
import com.zhi.system.mapper.FriendLinkMapper;
import com.zhi.system.service.ICaptchaService;
import com.zhi.system.service.ISettingService;

/**
 * 前台友链申请的业务规则（从 /system/friendLink 控制器下沉到服务层）。
 *
 * <p>关键回归：这条链路必须能在**没有登录用户**的情况下写库。{@code insertFriendLink()} 会用
 * {@code SecurityUtils.getUsername()} 覆写 {@code create_by}，匿名请求下它抛
 * {@code ServiceException(401)}，于是「开启了友链申请但游客提交不了」——
 * dev 库该开关是 false，所以这个缺陷一直没暴露，只能靠服务层用例钉住。</p>
 */
@ExtendWith(MockitoExtension.class)
class FriendLinkApplyServiceTest {

    @Mock
    private FriendLinkMapper friendLinkMapper;

    @Mock
    private ISettingService settingService;

    @Mock
    private ICaptchaService captchaService;

    @InjectMocks
    private FriendLinkServiceImpl friendLinkService;

    private FriendLink application;

    @BeforeEach
    void setUp() {
        application = new FriendLink();
        application.setName(" 申请站点 ");
        application.setUrl(" https://blog.example.com ");
        application.setCode("1234");
        application.setUuid("uuid-abc");
    }

    private void applyEnabled() {
        when(settingService.selectSettingValueByKey("friend_link_apply_enabled")).thenReturn("true");
    }

    @Test
    void anonymousApplyIsStoredForReviewWithoutTouchingLoginContext() {
        applyEnabled();
        when(friendLinkMapper.insertFriendLink(any(FriendLink.class))).thenReturn(1);

        assertEquals(1, friendLinkService.applyFromFront(application));

        ArgumentCaptor<FriendLink> saved = ArgumentCaptor.forClass(FriendLink.class);
        verify(friendLinkMapper).insertFriendLink(saved.capture());
        assertEquals("游客申请", saved.getValue().getCreateBy());
        assertEquals("2", saved.getValue().getStatus(), "申请必须进入待审核");
        assertEquals("0", saved.getValue().getDelFlag());
        assertEquals("申请站点", saved.getValue().getName());
        assertEquals("https://blog.example.com", saved.getValue().getUrl());
        // 见 adminInsertPathRequiresLoginContext：不能复用 insertFriendLink()，它要读登录用户
    }

    /** 主键由服务端决定，不接受请求体传入，否则游客可以指定要覆盖哪条记录。 */
    @Test
    void clientIdIsIgnored() {
        application.setId(99L);
        applyEnabled();
        when(friendLinkMapper.insertFriendLink(any(FriendLink.class))).thenReturn(1);

        friendLinkService.applyFromFront(application);

        ArgumentCaptor<FriendLink> saved = ArgumentCaptor.forClass(FriendLink.class);
        verify(friendLinkMapper).insertFriendLink(saved.capture());
        assertNull(saved.getValue().getId());
    }

    /**
     * 对照用例：后台录入路径依赖登录上下文。
     *
     * <p>这解释了为什么前台申请必须绕开 {@code insertFriendLink()} —— 匿名请求下它会抛
     * {@code ServiceException(401)}，把整条公开链路打死。</p>
     */
    @Test
    void adminInsertPathRequiresLoginContext() {
        assertThrows(ServiceException.class, () -> friendLinkService.insertFriendLink(application));
    }

    @Test
    void captchaIsValidatedBeforeInsert() {
        applyEnabled();
        when(friendLinkMapper.insertFriendLink(any(FriendLink.class))).thenReturn(1);

        friendLinkService.applyFromFront(application);

        verify(captchaService).validate("1234", "uuid-abc");
    }

    @Test
    void disabledApplySwitchRejectsSubmission() {
        when(settingService.selectSettingValueByKey("friend_link_apply_enabled")).thenReturn("false");

        ServiceException error = assertThrows(ServiceException.class,
            () -> friendLinkService.applyFromFront(application));

        assertEquals("本站暂未开放友链申请", error.getMessage());
        verify(friendLinkMapper, never()).insertFriendLink(any(FriendLink.class));
    }

    /** 必填与长度校验在开关与验证码之前，坏请求不该白烧一次验证码额度。 */
    @Test
    void rejectsMissingOrOversizedFields() {
        FriendLink blankName = new FriendLink();
        blankName.setName("   ");
        blankName.setUrl("https://a.com");
        assertTrue(assertThrows(ServiceException.class, () -> friendLinkService.applyFromFront(blankName))
            .getMessage().contains("网站名称"));

        FriendLink blankUrl = new FriendLink();
        blankUrl.setName("ok");
        blankUrl.setUrl("");
        assertTrue(assertThrows(ServiceException.class, () -> friendLinkService.applyFromFront(blankUrl))
            .getMessage().contains("网站地址"));

        FriendLink longUrl = new FriendLink();
        longUrl.setName("ok");
        longUrl.setUrl("u".repeat(256));
        assertTrue(assertThrows(ServiceException.class, () -> friendLinkService.applyFromFront(longUrl))
            .getMessage().contains("255"));

        verify(friendLinkMapper, never()).insertFriendLink(any(FriendLink.class));
    }

    /** 超长描述/Logo 截断而不是报错，与旧控制器行为一致。 */
    @Test
    void longDescriptionAndLogoAreTruncated() {
        application.setDescription("d".repeat(300));
        application.setLogo("l".repeat(300));
        applyEnabled();
        when(friendLinkMapper.insertFriendLink(any(FriendLink.class))).thenReturn(1);

        friendLinkService.applyFromFront(application);

        assertEquals(255, application.getDescription().length());
        assertEquals(255, application.getLogo().length());
    }
}
