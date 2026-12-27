package com.zhi.framework.security.filter;

import java.util.concurrent.atomic.AtomicBoolean;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Cookie 鉴权后的 CSRF 来源校验：生产拦截跨站写请求，放行同源/无来源/显式 CORS 来源；
 * 非生产环境保持本地跨端口调试可用。
 */
class CsrfOriginFilterTest
{
    private CsrfOriginFilter filter;

    @BeforeEach
    void setUp()
    {
        filter = new CsrfOriginFilter();
        ReflectionTestUtils.setField(filter, "activeProfile", "prod");
        ReflectionTestUtils.setField(filter, "allowedOrigins", "");
    }

    private boolean run(MockHttpServletRequest request, MockHttpServletResponse response) throws Exception
    {
        AtomicBoolean called = new AtomicBoolean(false);
        FilterChain chain = (req, res) -> called.set(true);
        filter.doFilter(request, response, chain);
        return called.get();
    }

    private MockHttpServletRequest request(String method, String host, String origin)
    {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/system/article");
        request.addHeader("Host", host);
        if (origin != null)
        {
            request.addHeader("Origin", origin);
        }
        return request;
    }

    @Test
    void sameOriginWriteIsAllowed() throws Exception
    {
        MockHttpServletResponse response = new MockHttpServletResponse();
        assertThat(run(request("POST", "blog.example.com", "https://blog.example.com"), response)).isTrue();
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void crossOriginWriteIsRejectedInProduction() throws Exception
    {
        MockHttpServletResponse response = new MockHttpServletResponse();
        assertThat(run(request("POST", "blog.example.com", "https://evil.example.com"), response)).isFalse();
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).contains("跨站请求被拒绝");
    }

    @Test
    void missingOriginIsAllowedForNonBrowserClients() throws Exception
    {
        assertThat(run(request("POST", "blog.example.com", null), new MockHttpServletResponse())).isTrue();
    }

    @Test
    void safeMethodsAreNotBlocked() throws Exception
    {
        MockHttpServletRequest get = request("GET", "blog.example.com", "https://evil.example.com");
        assertThat(run(get, new MockHttpServletResponse())).isTrue();
    }

    @Test
    void devProfileKeepsLocalCrossPortDebugWorking() throws Exception
    {
        ReflectionTestUtils.setField(filter, "activeProfile", "dev");
        MockHttpServletRequest request = request("POST", "localhost:8080", "http://localhost:3000");
        assertThat(run(request, new MockHttpServletResponse())).isTrue();
    }

    @Test
    void explicitlyAllowedCorsOriginIsAllowed() throws Exception
    {
        ReflectionTestUtils.setField(filter, "allowedOrigins", "https://app.example.com");
        MockHttpServletRequest request = request("POST", "api.example.com", "https://app.example.com");
        assertThat(run(request, new MockHttpServletResponse())).isTrue();
    }

    @Test
    void crossSiteRefererIsRejectedWhenOriginAbsent() throws Exception
    {
        MockHttpServletRequest request = request("POST", "blog.example.com", null);
        request.addHeader("Referer", "https://evil.example.com/form");
        assertThat(run(request, new MockHttpServletResponse())).isFalse();
    }
}
