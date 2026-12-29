package com.zhi.framework.web.exception;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingPathVariableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import com.zhi.common.constant.HttpStatus;
import com.zhi.common.core.domain.AjaxResult;
import com.zhi.common.core.text.Convert;
import com.zhi.common.exception.DemoModeException;
import com.zhi.common.exception.ServiceException;
import com.zhi.common.utils.StringUtils;
import com.zhi.common.utils.html.EscapeUtil;

/**
 * 全局异常处理器
 * 
 * @author ruoyi
 */
@RestControllerAdvice
public class GlobalExceptionHandler
{
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /**
     * 权限校验异常
     */
    @ExceptionHandler(AccessDeniedException.class)
    public org.springframework.http.ResponseEntity<AjaxResult> handleAccessDeniedException(AccessDeniedException e,
            HttpServletRequest request)
    {
        String requestURI = request.getRequestURI();
        log.error("请求地址'{}',权限校验失败'{}'", requestURI, e.getMessage());
        // 权限不足返回真实 HTTP 403；body.code 保持 403 兼容旧前端（前端错误分支同时读取 response.data）
        return org.springframework.http.ResponseEntity.status(org.springframework.http.HttpStatus.FORBIDDEN)
            .body(AjaxResult.error(HttpStatus.FORBIDDEN, "没有权限，请联系管理员授权"));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public AjaxResult handleHttpRequestMethodNotSupported(HttpRequestMethodNotSupportedException e,
            HttpServletRequest request)
    {
        String requestURI = request.getRequestURI();
        log.error("请求地址'{}',不支持'{}'请求", requestURI, e.getMethod());
        return AjaxResult.error(e.getMessage());
    }

    /**
     * 业务异常
     */
    @ExceptionHandler(ServiceException.class)
    public AjaxResult handleServiceException(ServiceException e, HttpServletRequest request)
    {
        log.error(e.getMessage(), e);
        Integer code = e.getCode();
        if (StringUtils.isNotNull(code))
        {
            setHttpStatus(code >= 400 && code <= 599 ? code : 400);
            return AjaxResult.error(code, e.getMessage());
        }
        // 无自定义 code 的 ServiceException 是业务规则拒绝，HTTP 用 400 表达；body.code 保持 500 兼容旧前端
        setHttpStatus(400);
        return AjaxResult.error(e.getMessage());
    }

    /**
     * 请求路径中缺少必需的路径变量
     */
    @ExceptionHandler(MissingPathVariableException.class)
    public AjaxResult handleMissingPathVariableException(MissingPathVariableException e, HttpServletRequest request)
    {
        String requestURI = request.getRequestURI();
        log.error("请求路径中缺少必需的路径变量'{}',发生系统异常.", requestURI, e);
        return AjaxResult.error(String.format("请求路径中缺少必需的路径变量[%s]", e.getVariableName()));
    }

    /**
     * 请求参数类型不匹配
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public AjaxResult handleMethodArgumentTypeMismatchException(MethodArgumentTypeMismatchException e, HttpServletRequest request)
    {
        String requestURI = request.getRequestURI();
        String value = Convert.toStr(e.getValue());
        if (StringUtils.isNotEmpty(value))
        {
            value = EscapeUtil.clean(value);
        }
        log.error("请求参数类型不匹配'{}',发生系统异常.", requestURI, e);
        setHttpStatus(400);
        Class<?> requiredType = e.getRequiredType();
        String typeName = requiredType != null ? requiredType.getName() : "未知类型";
        return AjaxResult.error(String.format("请求参数类型不匹配，参数[%s]要求类型为：'%s'，但输入值为：'%s'", e.getName(), typeName, value));
    }

    /**
     * 上传超出大小限制。
     *
     * <p>没有这个处理器时，{@code MaxUploadSizeExceededException} 会落到
     * {@code handleRuntimeException} 变成「系统繁忙，请稍后重试」—— 用户看不出是自己传的文件太大，
     * 只会反复重试。上传上限有三处（nginx {@code client_max_body_size}、
     * {@code spring.servlet.multipart.max-file-size}、前端组件默认 5MB），
     * 其中只有后两处会走到这里，所以文案不写死数字，让运维按实际配置解释。</p>
     */
    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    public org.springframework.http.ResponseEntity<AjaxResult> handleMaxUploadSizeExceededException(
            org.springframework.web.multipart.MaxUploadSizeExceededException e, HttpServletRequest request)
    {
        log.warn("请求地址'{}'上传文件超过大小限制: {}", request.getRequestURI(), e.getMessage());
        // 上传超限返回真实 HTTP 413（而非 200 + body.code），网关/CDN 与监控才能正确识别
        return org.springframework.http.ResponseEntity.status(org.springframework.http.HttpStatus.PAYLOAD_TOO_LARGE)
            .body(AjaxResult.error("上传文件超过大小限制，请压缩后重试或联系管理员调整上传上限"));
    }

    /**
     * 拦截未知的运行时异常
     *
     * 注意：这里**不得**把 e.getMessage() 回给客户端。该兜底会捕获 JDBC/MyBatis 异常，
     * 其消息常含表名/列名/SQL 片段（本项目历史上就出现过
     * "Unknown column 'create_by' in 'field list'"），直接回传等于信息泄漏。
     * 原始消息只进服务端日志，客户端统一收到固定文案。
     */
    @ExceptionHandler(RuntimeException.class)
    public AjaxResult handleRuntimeException(RuntimeException e, HttpServletRequest request)
    {
        String requestURI = request.getRequestURI();
        log.error("请求地址'{}',发生未知异常.", requestURI, e);
        setHttpStatus(500);
        return AjaxResult.error("系统繁忙，请稍后重试");
    }

    /**
     * 系统异常
     *
     * 同 handleRuntimeException：原始异常消息只写日志，不回传客户端。
     */
    @ExceptionHandler(Exception.class)
    public AjaxResult handleException(Exception e, HttpServletRequest request)
    {
        String requestURI = request.getRequestURI();
        log.error("请求地址'{}',发生系统异常.", requestURI, e);
        setHttpStatus(500);
        return AjaxResult.error("系统繁忙，请稍后重试");
    }

    /**
     * 自定义验证异常
     */
    @ExceptionHandler(BindException.class)
    public AjaxResult handleBindException(BindException e)
    {
        log.error(e.getMessage(), e);
        String message = e.getAllErrors().get(0).getDefaultMessage();
        setHttpStatus(400);
        return AjaxResult.error(message);
    }

    /**
     * 自定义验证异常
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public Object handleMethodArgumentNotValidException(MethodArgumentNotValidException e)
    {
        log.error(e.getMessage(), e);
        FieldError fieldError = e.getBindingResult().getFieldError();
        String message = fieldError != null ? fieldError.getDefaultMessage() : "参数验证失败";
        setHttpStatus(400);
        return AjaxResult.error(message);
    }

    /**
     * 演示模式异常
     */
    @ExceptionHandler(DemoModeException.class)
    public AjaxResult handleDemoModeException(DemoModeException e)
    {
        setHttpStatus(403);
        return AjaxResult.error("演示模式，不允许操作");
    }

    /**
     * 404页面未找到异常
     */
    @ExceptionHandler(NoHandlerFoundException.class)
    public AjaxResult handleNoHandlerFoundException(NoHandlerFoundException e, HttpServletRequest request)
    {
        String requestURI = request.getRequestURI();
        log.error("请求地址'{}'未找到，发生404异常.", requestURI, e);
        // 只回一句可读文案：请求地址已在日志里，不把 URI 和异常细节回显给前端
        setHttpStatus(404);
        return AjaxResult.error(HttpStatus.NOT_FOUND, "请求的页面或资源不存在");
    }

    /**
     * 将异常对应的 HTTP 状态写入当前响应（直接单元测试没有响应上下文时静默跳过）。
     *
     * <p>此前除 403/413 外所有异常都通过 HTTP 200 + body.code 返回，网关/APM 只看到成功；
     * body.code 继续保持原值以兼容既有前端，HTTP 状态码则表达真实语义。</p>
     */
    private void setHttpStatus(int status)
    {
        try
        {
            if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
                && attributes.getResponse() != null)
            {
                attributes.getResponse().setStatus(status);
            }
        }
        catch (Exception ignored)
        {
            // 响应已提交或无上下文时忽略，不影响异常响应体
        }
    }
}
