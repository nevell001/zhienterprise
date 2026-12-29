package com.zhi.web.controller.site;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhi.common.exception.ServiceException;
import com.zhi.framework.web.exception.GlobalExceptionHandler;
import com.zhi.system.domain.FriendLink;
import com.zhi.system.service.IFriendLinkService;
import com.zhi.system.service.ISettingService;

/**
 * 前台友链接口迁移到 /api/friendlink 后的行为守卫。
 *
 * <p>这两个端点原来挂在管理控制器的 {@code /system/friendLink/front/**} 上，并在 SecurityConfig
 * 里硬编码通配 permitAll——以后谁在该控制器再加一个 {@code /front/xxx} 就会自动公开。迁移后
 * 公开路径统一以 {@code @Anonymous} 为准，本测试同时锁住新的 URL 与响应形状。</p>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class FrontFriendLinkControllerTest {

    private MockMvc mockMvc;
    private IFriendLinkService friendLinkService;
    private ISettingService settingService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        friendLinkService = org.mockito.Mockito.mock(IFriendLinkService.class);
        settingService = org.mockito.Mockito.mock(ISettingService.class);
        FrontFriendLinkController controller = new FrontFriendLinkController();
        ReflectionTestUtils.setField(controller, "friendLinkService", friendLinkService);
        ReflectionTestUtils.setField(controller, "settingService", settingService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
    }

    @Test
    void listReturnsPublicLinksUnderApiNamespace() throws Exception {
        FriendLink link = new FriendLink();
        link.setId(1L);
        link.setName("测试友情链接");
        link.setUrl("https://example.com");
        link.setStatus("0");
        List<FriendLink> links = new ArrayList<>();
        links.add(link);
        when(settingService.selectSettingValueByKey("friend_link_enabled")).thenReturn("true");
        when(friendLinkService.selectFrontFriendLinkList()).thenReturn(links);

        mockMvc.perform(get("/api/friendlink/list").contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200))
            .andExpect(jsonPath("$.data[0].name").value("测试友情链接"));

        verify(friendLinkService).selectFrontFriendLinkList();
    }

    /** 开关关闭时返回空数组而不是报错，前端据此整块隐藏。 */
    @Test
    void listReturnsEmptyWhenFeatureDisabled() throws Exception {
        when(settingService.selectSettingValueByKey("friend_link_enabled")).thenReturn("false");

        mockMvc.perform(get("/api/friendlink/list"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200))
            .andExpect(jsonPath("$.data").isEmpty());

        verify(friendLinkService, never()).selectFrontFriendLinkList();
    }

    /** 响应包络仍是 AjaxResult.data（管理端 /system/friendLink/list 用的是 TableDataInfo，形状不同）。 */
    @Test
    void applyDelegatesToServiceAndReturnsSuccessEnvelope() throws Exception {
        when(friendLinkService.applyFromFront(any(FriendLink.class))).thenReturn(1);

        mockMvc.perform(post("/api/friendlink/apply")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "name", "申请站点", "url", "https://blog.example.com",
                    "code", "1234", "uuid", "uuid-abc"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200));

        verify(friendLinkService).applyFromFront(any(FriendLink.class));
    }

    /** 服务层规则失败时，全局异常处理要把它转成可读文案，而不是 500 空响应。 */
    @Test
    void applySurfacesServiceRejectionMessage() throws Exception {
        when(friendLinkService.applyFromFront(any(FriendLink.class)))
            .thenThrow(new ServiceException("本站暂未开放友链申请"));

        mockMvc.perform(post("/api/friendlink/apply")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("name", "x", "url", "https://a.com"))))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value(500))
            .andExpect(jsonPath("$.msg").value("本站暂未开放友链申请"));
    }

    /** 旧的管理端公开路径必须彻底消失，否则 SecurityConfig 里的通配放开还能被复用。 */
    @Test
    void adminControllerNoLongerExposesPublicEndpoints() {
        List<String> leftovers = new ArrayList<>();
        for (java.lang.reflect.Method method : com.zhi.system.controller.FriendLinkController.class
            .getDeclaredMethods()) {
            org.springframework.web.bind.annotation.RequestMapping mapping =
                org.springframework.core.annotation.AnnotatedElementUtils.findMergedAnnotation(method,
                    org.springframework.web.bind.annotation.RequestMapping.class);
            if (mapping == null) {
                continue;
            }
            for (String path : mapping.value()) {
                if (path.contains("front") || path.equals("/apply")) {
                    leftovers.add(method.getName() + " -> " + path);
                }
            }
            if (method.isAnnotationPresent(com.zhi.common.annotation.Anonymous.class)) {
                leftovers.add(method.getName() + " 仍带 @Anonymous");
            }
        }
        org.junit.jupiter.api.Assertions.assertTrue(leftovers.isEmpty(),
            "管理控制器仍残留公开友链端点：" + leftovers);
    }

    /** 安全配置不得再为 /system/** 硬编码放行：那是第二份允许清单，会与 @Anonymous 扫描结果分叉。 */
    @Test
    void securityConfigHasNoHardcodedSystemPermitAll() throws Exception {
        String source = java.nio.file.Files.readString(
            java.nio.file.Path.of("..", "zhi-framework", "src", "main", "java", "com", "zhi", "framework",
                "config", "SecurityConfig.java"));

        org.junit.jupiter.api.Assertions.assertFalse(source.contains("/system/friendLink"),
            "SecurityConfig 不应再硬编码友链管理路径的 permitAll");
    }
}
