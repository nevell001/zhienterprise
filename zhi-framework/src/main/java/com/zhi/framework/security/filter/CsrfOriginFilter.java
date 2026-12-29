package com.zhi.framework.security.filter;

import java.io.IOException;
import java.net.URI;

import com.zhi.framework.config.AppEnv;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Cookie 登录态的 CSRF 纵深防护：生产环境对不安全方法校验 Origin/Referer 与请求 Host 同源。
 *
 * <p>JWT 改存 HttpOnly Cookie 后，浏览器会自动附带凭证；SameSite=Lax 已能拦住大多数跨站
 * POST，但这里再校验 Origin（缺省用 Referer），阻止同站不同源/旧浏览器语义差异带来的 CSRF。
 * 没有 Origin/Referer 的请求（curl、服务端调用、测试）放行；显式配置的 CORS 允许来源也放行，
 * 与现有跨域策略保持一致。非生产环境跳过（本地跨端口调试）。</p>
 */
@Component
public class CsrfOriginFilter extends OncePerRequestFilter
{
    @Value("${spring.profiles.active:dev}")
    private String activeProfile;

    @Value("${security.cors.allowed-origins:}")
    private String allowedOrigins;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException
    {
        // 与 SecurityConfig / SecurityConfigValidator 共用同一个环境判定：
        // 曾经这里是 "prod".equals()，而校验器认 production，于是 profile 写成 production 时
        // 密钥按生产收紧、CSRF 同源校验却被整段跳过。
        if (!AppEnv.isProduction(activeProfile) || isSafeMethod(request.getMethod())
                || !isCrossOrigin(request))
        {
            chain.doFilter(request, response);
            return;
        }
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"code\":403,\"msg\":\"跨站请求被拒绝，请刷新页面后重试\"}");
    }

    private boolean isSafeMethod(String method)
    {
        return "GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method)
            || "OPTIONS".equalsIgnoreCase(method) || "TRACE".equalsIgnoreCase(method);
    }

    private boolean isCrossOrigin(HttpServletRequest request)
    {
        String origin = request.getHeader("Origin");
        String source = origin != null && !origin.isEmpty() ? origin : request.getHeader("Referer");
        if (source == null || source.isEmpty())
        {
            // 非浏览器客户端（curl/服务端调用）不携带 Origin/Referer，不是 CSRF 载体
            return false;
        }
        if ("null".equals(source))
        {
            return true;
        }
        String normalizedOrigin = originOf(source);
        if (normalizedOrigin != null && isAllowedCorsOrigin(normalizedOrigin))
        {
            return false;
        }
        return !matchesRequestHost(source, request);
    }

    private String originOf(String source)
    {
        try
        {
            URI uri = URI.create(source);
            if (uri.getScheme() == null || uri.getHost() == null)
            {
                return null;
            }
            return uri.getScheme() + "://" + uri.getRawAuthority();
        }
        catch (Exception e)
        {
            return null;
        }
    }

    private boolean isAllowedCorsOrigin(String origin)
    {
        if (allowedOrigins == null || allowedOrigins.trim().isEmpty())
        {
            return false;
        }
        CorsConfiguration config = new CorsConfiguration();
        for (String pattern : allowedOrigins.split(","))
        {
            String trimmed = pattern.trim();
            if (trimmed.isEmpty())
            {
                continue;
            }
            if ("*".equals(trimmed))
            {
                // 生产配置了通配 CORS 时与现有跨域策略保持一致
                return true;
            }
            config.addAllowedOriginPattern(trimmed);
        }
        return config.checkOrigin(origin) != null;
    }

    private boolean matchesRequestHost(String source, HttpServletRequest request)
    {
        try
        {
            URI uri = URI.create(source);
            String originHost = uri.getHost();
            if (originHost == null)
            {
                return false;
            }
            String hostHeader = request.getHeader("Host");
            if (hostHeader == null || hostHeader.isEmpty())
            {
                hostHeader = request.getServerName();
                if (request.getServerPort() > 0)
                {
                    hostHeader = hostHeader + ":" + request.getServerPort();
                }
            }
            String requestHost = stripPort(hostHeader);
            return originHost.equalsIgnoreCase(requestHost)
                || originHost.equalsIgnoreCase(requestHost.replace("[", "").replace("]", ""));
        }
        catch (Exception e)
        {
            return false;
        }
    }

    private String stripPort(String host)
    {
        if (host == null)
        {
            return "";
        }
        if (host.startsWith("["))
        {
            int end = host.indexOf(']');
            return end > 0 ? host.substring(0, end + 1) : host;
        }
        int colon = host.indexOf(':');
        return colon > 0 ? host.substring(0, colon) : host;
    }
}
