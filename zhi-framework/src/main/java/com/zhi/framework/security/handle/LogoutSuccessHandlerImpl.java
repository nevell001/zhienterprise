package com.zhi.framework.security.handle;

import java.io.IOException;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.LogoutSuccessHandler;
import com.alibaba.fastjson2.JSON;
import com.zhi.common.constant.Constants;
import com.zhi.common.core.domain.AjaxResult;
import com.zhi.common.core.domain.model.LoginUser;
import com.zhi.common.utils.MessageUtils;
import com.zhi.common.utils.ServletUtils;
import com.zhi.common.utils.StringUtils;
import com.zhi.framework.manager.AsyncManager;
import com.zhi.framework.manager.factory.AsyncFactory;
import com.zhi.framework.web.service.TokenService;
import com.zhi.framework.web.service.AuthCookieService;

/**
 * 自定义退出处理类 返回成功
 * 
 * @author ruoyi
 */
@Configuration
public class LogoutSuccessHandlerImpl implements LogoutSuccessHandler
{
    @Autowired
    private TokenService tokenService;

    @Autowired
    private AuthCookieService authCookieService;

    /**
     * 退出处理
     * 
     * @return
     */
    @Override
    public void onLogoutSuccess(HttpServletRequest request, HttpServletResponse response, Authentication authentication)
            throws IOException, ServletException
    {
        LoginUser loginUser = tokenService.getLoginUser(request);
        if (StringUtils.isNotNull(loginUser))
        {
            String userName = loginUser.getUsername();
            // 删除用户缓存记录
            tokenService.delLoginUser(loginUser.getToken());
            // 记录用户退出日志
            AsyncManager.me().execute(AsyncFactory.recordLogininfor(userName, Constants.LOGOUT, MessageUtils.message("user.logout.success")));
        }
        // 无论服务端 token 是否还有效，都要让浏览器清掉 HttpOnly JWT 与登录提示 Cookie
        authCookieService.clear(request, response);
        ServletUtils.renderString(response, JSON.toJSONString(AjaxResult.success(MessageUtils.message("user.logout.success"))));
    }
}
