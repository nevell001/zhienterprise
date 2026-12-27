package com.zhi.framework.web.service;

import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 登录 Cookie 契约：JWT 必须 HttpOnly + SameSite=Lax，提示 Cookie 不含敏感信息，
 * 退出时三者都被 Max-Age=0 清理。
 */
class AuthCookieServiceTest
{
    private AuthCookieService service;

    @BeforeEach
    void setUp()
    {
        service = new AuthCookieService();
        ReflectionTestUtils.setField(service, "rememberMeMinutes", 10080L);
    }

    private MockHttpServletRequest secureRequest()
    {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Forwarded-Proto", "https");
        return request;
    }

    @Test
    void issueWritesHttpOnlyJwtCookieAndNonSensitiveHint()
    {
        MockHttpServletRequest request = secureRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.issue(request, response, "jwt-123", true);

        List<String> cookies = response.getHeaders("Set-Cookie");
        String jwt = cookies.stream().filter(c -> c.startsWith("Zhi-Token=")).findFirst().orElseThrow();
        String hint = cookies.stream().filter(c -> c.startsWith("Zhi-Auth=")).findFirst().orElseThrow();

        assertThat(jwt).contains("HttpOnly").contains("Secure").contains("SameSite=Lax")
            .contains("Max-Age=604800").contains("jwt-123");
        assertThat(hint).doesNotContain("HttpOnly").contains("SameSite=Lax").contains("Zhi-Auth=1");
    }

    @Test
    void sessionLoginOmitsMaxAgeAndSecureOnPlainHttp()
    {
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.issue(new MockHttpServletRequest(), response, "jwt-session", false);

        String jwt = response.getHeaders("Set-Cookie").stream()
            .filter(c -> c.startsWith("Zhi-Token=")).findFirst().orElseThrow();
        assertThat(jwt).contains("HttpOnly").doesNotContain("Max-Age").doesNotContain("Secure");
    }

    @Test
    void clearExpiresJwtLegacyAndHintCookies()
    {
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.clear(secureRequest(), response);

        String all = response.getHeaders("Set-Cookie").stream().collect(Collectors.joining("\n"));
        assertThat(all).contains("Zhi-Token=;").contains("Admin-Token=;").contains("Site-Token=;")
            .contains("Zhi-Auth=;");
        assertThat(all).contains("Max-Age=0").contains("HttpOnly");
    }
}
