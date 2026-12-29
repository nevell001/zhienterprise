package com.zhi.framework.web.exception;

import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

import com.zhi.common.constant.HttpStatus;
import com.zhi.common.core.domain.AjaxResult;
import com.zhi.common.core.page.TableDataInfo;

/**
 * 把包装体里的业务错误码落实到真实 HTTP 状态码。
 *
 * <p>控制器大量使用 {@code return AjaxResult.error(...)} / {@code TableDataInfo(code=500)} 表达失败，
 * 这些响应不经过全局异常处理器，此前一律 HTTP 200，网关、APM 与告警只看到成功。
 * 这里统一按 body.code 设置 HTTP 状态（4xx/5xx 原样，601 等非标准错误码映射为 400）。</p>
 *
 * <p>已经由异常处理器/安全入口设置过非 2xx 状态的响应不再改写；成功响应（code=200/0）也不动。
 * body.code 保持不变以兼容既有前端。</p>
 */
@RestControllerAdvice
public class HttpStatusResponseAdvice implements ResponseBodyAdvice<Object>
{
    @Override
    public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType)
    {
        return true;
    }

    @Override
    public Object beforeBodyWrite(Object body, MethodParameter returnType, MediaType selectedContentType,
            Class<? extends HttpMessageConverter<?>> selectedConverterType, ServerHttpRequest request,
            ServerHttpResponse response)
    {
        int currentStatus = 200;
        if (response instanceof org.springframework.http.server.ServletServerHttpResponse servletResponse)
        {
            currentStatus = servletResponse.getServletResponse().getStatus();
        }
        if (currentStatus >= 400)
        {
            return body;
        }
        int code = codeOf(body);
        if (code >= 400 && code <= 599)
        {
            response.setStatusCode(HttpStatusCode.valueOf(code));
        }
        else if (code == 601 || code == 602)
        {
            // 非标准业务码（如验证码错误/参数问题）按 400 返回
            response.setStatusCode(HttpStatusCode.valueOf(400));
        }
        return body;
    }

    private int codeOf(Object body)
    {
        if (body instanceof AjaxResult result)
        {
            Object value = result.get(AjaxResult.CODE_TAG);
            if (value instanceof Number number)
            {
                return number.intValue();
            }
            try
            {
                return value == null ? 0 : Integer.parseInt(value.toString());
            }
            catch (NumberFormatException ignored)
            {
                return 0;
            }
        }
        if (body instanceof TableDataInfo table)
        {
            return table.getCode();
        }
        return 0;
    }
}
