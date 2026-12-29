package com.zhi.framework.web.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.mock.web.MockHttpServletResponse;

import com.zhi.common.core.domain.AjaxResult;
import com.zhi.common.core.page.TableDataInfo;

/** 业务错误码落到真实 HTTP 状态，成功响应不动，已有 4xx/5xx 不覆盖。 */
class HttpStatusResponseAdviceTest
{
    private final HttpStatusResponseAdvice advice = new HttpStatusResponseAdvice();

    private MockHttpServletResponse responseOf() { return new MockHttpServletResponse(); }

    @Test
    void errorBodyCodeBecomesHttpStatus()
    {
        MockHttpServletResponse servlet = responseOf();
        Object body = AjaxResult.error("文章不存在");
        advice.beforeBodyWrite(body, null, null, null, null, new ServletServerHttpResponse(servlet));

        assertEquals(500, servlet.getStatus());
    }

    @Test
    void nonStandardBusinessCodeBecomes400()
    {
        MockHttpServletResponse servlet = responseOf();
        advice.beforeBodyWrite(AjaxResult.error(601, "验证码错误"), null, null, null, null,
            new ServletServerHttpResponse(servlet));

        assertEquals(400, servlet.getStatus());
    }

    @Test
    void successBodyKeeps200()
    {
        MockHttpServletResponse servlet = responseOf();
        advice.beforeBodyWrite(AjaxResult.success("ok"), null, null, null, null,
            new ServletServerHttpResponse(servlet));

        assertEquals(200, servlet.getStatus());
    }

    @Test
    void tableDataInfoErrorCodeAlsoMapped()
    {
        MockHttpServletResponse servlet = responseOf();
        TableDataInfo table = new TableDataInfo();
        table.setCode(500);
        advice.beforeBodyWrite(table, null, null, null, null, new ServletServerHttpResponse(servlet));

        assertEquals(500, servlet.getStatus());
    }

    @Test
    void alreadyErrorStatusIsNotOverridden()
    {
        MockHttpServletResponse servlet = responseOf();
        servlet.setStatus(403);
        advice.beforeBodyWrite(AjaxResult.error(500, "x"), null, null, null, null,
            new ServletServerHttpResponse(servlet));

        assertEquals(403, servlet.getStatus());
    }
}
