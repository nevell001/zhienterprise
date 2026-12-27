package com.zhi.common.utils.text;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 占位符渲染单测（邮件模板 mail_template_* 的渲染核心）
 */
class PlaceholderRendererTest
{
    @Test
    void rendersKnownPlaceholders()
    {
        Map<String, String> vars = new HashMap<>();
        vars.put("code", "123456");
        vars.put("expire", "5");
        assertEquals("您的验证码是：123456\n有效期：5 分钟",
            PlaceholderRenderer.render("您的验证码是：{code}\n有效期：{expire} 分钟", vars));
    }

    @Test
    void keepsUnknownPlaceholders()
    {
        Map<String, String> vars = new HashMap<>();
        vars.put("a", "1");
        assertEquals("{unknown}-1", PlaceholderRenderer.render("{unknown}-{a}", vars));
    }

    @Test
    void nullValueBecomesEmpty()
    {
        Map<String, String> vars = new HashMap<>();
        vars.put("x", null);
        assertEquals("-tail", PlaceholderRenderer.render("{x}-tail", vars));
    }

    @Test
    void handlesEmptyInputs()
    {
        assertNull(PlaceholderRenderer.render(null, new HashMap<>()));
        assertEquals("plain", PlaceholderRenderer.render("plain", null));
        assertEquals("", PlaceholderRenderer.render("", new HashMap<>()));
    }

    @Test
    void rendersRepeatedPlaceholder()
    {
        Map<String, String> vars = new HashMap<>();
        vars.put("s", "x");
        assertEquals("x-x-x", PlaceholderRenderer.render("{s}-{s}-{s}", vars));
    }
}
