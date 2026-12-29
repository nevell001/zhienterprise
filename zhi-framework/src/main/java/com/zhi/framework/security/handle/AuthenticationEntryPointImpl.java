package com.zhi.framework.security.handle;

import java.io.IOException;
import java.io.Serializable;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import com.alibaba.fastjson2.JSON;
import com.zhi.common.constant.HttpStatus;
import com.zhi.common.core.domain.AjaxResult;
import com.zhi.common.utils.ServletUtils;
import com.zhi.common.utils.StringUtils;

/**
 * 认证失败处理类 返回未授权
 * 
 * @author ruoyi
 */
@Component
public class AuthenticationEntryPointImpl implements AuthenticationEntryPoint, Serializable
{
    private static final long serialVersionUID = -8970718410437077606L;

    @Autowired(required = false)
    private transient ApplicationContext applicationContext;

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException e)
            throws IOException
    {
        // 未认证的请求先分辨「路径不存在」与「路径存在但需要登录」：
        // 旧实现一律 HTTP 200 + code 401，前端只能把站点路径的 401 降级成空数据，
        // 结果接口名写错时页面静默空白，APM 也永远只看到 200。
        if (!hasMatchingHandler(request))
        {
            response.setStatus(HttpStatus.NOT_FOUND);
            ServletUtils.renderString(response, HttpStatus.NOT_FOUND,
                JSON.toJSONString(AjaxResult.error(HttpStatus.NOT_FOUND,
                    StringUtils.format("请求的资源不存在：{}", request.getRequestURI()))));
            return;
        }
        int code = HttpStatus.UNAUTHORIZED;
        String msg = StringUtils.format("请求访问：{}，认证失败，无法访问系统资源", request.getRequestURI());
        ServletUtils.renderString(response, HttpStatus.UNAUTHORIZED, JSON.toJSONString(AjaxResult.error(code, msg)));
    }

    /**
     * 当前请求是否存在控制器映射。取不到映射信息时保守返回 true（按认证失败处理，不误报 404）。
     */
    private boolean hasMatchingHandler(HttpServletRequest request)
    {
        if (applicationContext == null)
        {
            return true;
        }
        try
        {
            Object mapping = applicationContext.getBean("requestMappingHandlerMapping");
            if (mapping instanceof RequestMappingHandlerMapping handlerMapping)
            {
                return handlerMapping.getHandler(request) != null;
            }
        }
        catch (Exception ignored)
        {
            // 无法判定时按需要认证处理
        }
        return true;
    }
}
