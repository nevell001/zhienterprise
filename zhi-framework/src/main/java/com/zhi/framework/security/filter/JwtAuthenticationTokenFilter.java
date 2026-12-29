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
            if (loginUser.isMustChangePassword() && blocksForcedPasswordChange(request))
            {
                response.setStatus(HttpServletResponse.SC_OK);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write(
                    "{\"code\":" + MUST_CHANGE_PASSWORD_CODE + ",\"msg\":\"当前账号仍在使用默认密码，请先修改密码\"}");
                return;
            }
        }
        chain.doFilter(request, response);
    }

    /**
     * 需要改密的会话返回的状态码（RFC 6585 预定义：Upgrade Required）。
     * 前端 {@code utils/request.ts} 据此跳强制改密页，必须与 {@code errorCode.ts} 同步。
     */
    public static final int MUST_CHANGE_PASSWORD_CODE = 428;

    /**
     * 默认口令会话只允许访问改密接口与前台公开接口，后台管理面必须先改密。
     * 前后端都会拦截，避免只靠前端绕过。
     *
     * <p>这里是「枚举后台命名空间」的黑名单，因此**每新增一个后台前缀都必须同步**：
     * 统计接口就曾经因为挂在 {@code /statistics}、{@code /system-stats} 两个非 {@code /system}
     * 前缀下而漏网 —— 仍用默认口令的 admin 可以直接读全站 PV/UV、线索与用户统计。
     * 该风险由 {@code PasswordChangeGateContractTest} 扫描全部控制器映射兜住。
     * 声明为 public static 正是为了让那条契约测试能直接复用同一份判定，避免测试自己抄一份清单。</p>
     */
    public static boolean blocksForcedPasswordChange(HttpServletRequest request)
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
                || uri.startsWith("/tool/") || uri.startsWith("/manage/")
                || uri.startsWith("/statistics") || uri.startsWith("/system-stats"))
        {
            return true;
        }
        return uri.startsWith("/common/") && !uri.startsWith("/common/site/");
    }
}
