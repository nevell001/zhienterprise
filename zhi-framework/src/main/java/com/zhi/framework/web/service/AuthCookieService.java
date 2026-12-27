package com.zhi.framework.web.service;

import java.time.Duration;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Service;

import com.zhi.common.constant.Constants;

/**
 * 登录 Cookie 下发/清理。
 *
 * <p>JWT 只放在 HttpOnly Cookie 中（JS 不可读）；另下发一个非敏感的登录态提示
 * Cookie 供前端路由判断使用。所有 Cookie 均 SameSite=Lax，HTTPS 场景加 Secure。</p>
 */
@Service
public class AuthCookieService
{
    @Value("${token.rememberMeExpireTime:10080}")
    private long rememberMeMinutes;

    /** 登录成功后下发 HttpOnly JWT 与登录提示 Cookie */
    public void issue(HttpServletRequest request, HttpServletResponse response, String token, boolean rememberMe)
    {
        boolean secure = isSecure(request);
        Duration maxAge = rememberMe ? Duration.ofMinutes(Math.max(1L, rememberMeMinutes)) : null;
        addCookie(response, Constants.TOKEN_COOKIE, token, true, secure, maxAge);
        addCookie(response, Constants.AUTH_HINT_COOKIE, "1", false, secure, maxAge);
        // 顺手清掉升级前遗留的 JS 可读令牌，避免同域 XSS 继续读到旧 JWT
        addCookie(response, Constants.LEGACY_TOKEN_COOKIE, "", true, secure, Duration.ZERO);
        addCookie(response, Constants.SITE_TOKEN_COOKIE, "", true, secure, Duration.ZERO);
    }

    /** 退出或会话失效时清理 JWT、旧站点 Token 与登录提示 */
    public void clear(HttpServletRequest request, HttpServletResponse response)
    {
        boolean secure = isSecure(request);
        Duration expired = Duration.ZERO;
        addCookie(response, Constants.TOKEN_COOKIE, "", true, secure, expired);
        addCookie(response, Constants.LEGACY_TOKEN_COOKIE, "", true, secure, expired);
        addCookie(response, Constants.SITE_TOKEN_COOKIE, "", true, secure, expired);
        addCookie(response, Constants.AUTH_HINT_COOKIE, "", false, secure, expired);
    }

    private void addCookie(HttpServletResponse response, String name, String value,
            boolean httpOnly, boolean secure, Duration maxAge)
    {
        ResponseCookie.ResponseCookieBuilder builder = ResponseCookie.from(name, value)
            .httpOnly(httpOnly)
            .secure(secure)
            .path("/")
            .sameSite("Lax");
        if (maxAge != null)
        {
            builder.maxAge(maxAge);
        }
        response.addHeader(HttpHeaders.SET_COOKIE, builder.build().toString());
    }

    private boolean isSecure(HttpServletRequest request)
    {
        // 生产由 nginx 终止 TLS 后转发，request.isSecure() 不可靠；以 X-Forwarded-Proto 兜底
        return request.isSecure() || "https".equalsIgnoreCase(request.getHeader("X-Forwarded-Proto"));
    }
}
