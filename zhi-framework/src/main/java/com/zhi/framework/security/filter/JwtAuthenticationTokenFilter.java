package com.zhi.framework.security.filter;

import java.io.IOException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import com.zhi.common.core.domain.model.LoginUser;
import com.zhi.common.utils.SecurityUtils;
import com.zhi.common.utils.StringUtils;
import com.zhi.framework.web.service.TokenService;

/**
 * token过滤器 验证token有效性
 * 
 * @author ruoyi
 */
@Component
public class JwtAuthenticationTokenFilter extends OncePerRequestFilter
{
    @Autowired
    private TokenService tokenService;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException
    {
        LoginUser loginUser = tokenService.getLoginUser(request);
        if (StringUtils.isNotNull(loginUser) && StringUtils.isNull(SecurityUtils.getAuthentication()))
        {
            tokenService.verifyToken(loginUser);
            UsernamePasswordAuthenticationToken authenticationToken = new UsernamePasswordAuthenticationToken(loginUser, null, loginUser.getAuthorities());
            authenticationToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
            SecurityContextHolder.getContext().setAuthentication(authenticationToken);
            if (loginUser.isMustChangePassword() && mustBlockUntilPasswordChanged(request))
            {
                response.setStatus(HttpServletResponse.SC_OK);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"code\":428,\"msg\":\"当前账号仍在使用默认密码，请先修改密码\"}");
                return;
            }
        }
        chain.doFilter(request, response);
    }

    /**
     * 默认口令会话只允许访问改密接口与前台公开接口，后台管理面（/system、/monitor、/tool、
     * /manage、/common 非公开部分）必须先改密。前后端都会拦截，避免只靠前端绕过。
     */
    private boolean mustBlockUntilPasswordChanged(HttpServletRequest request)
    {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod()))
        {
            return false;
        }
        String uri = request.getRequestURI();
        if (uri == null)
        {
            return false;
        }
        if ("/system/user/profile/updatePwd".equals(uri))
        {
            return false;
        }
        if (uri.startsWith("/system/") || uri.startsWith("/monitor/")
                || uri.startsWith("/tool/") || uri.startsWith("/manage/"))
        {
            return true;
        }
        return uri.startsWith("/common/") && !uri.startsWith("/common/site/");
    }
}
