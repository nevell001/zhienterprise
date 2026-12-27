package com.zhi.common.utils.text;

import java.util.Map;

import com.zhi.common.utils.StringUtils;

/**
 * 花括号占位符渲染：把模板里的 {key} 替换为变量值。
 *
 * <p>用于邮件模板（zhi_setting 的 mail_template_* 键，后台「邮件服务」页签可改）
 * 等场景；未命中的占位符原样保留，值为 null 替换为空串。</p>
 */
public final class PlaceholderRenderer
{
    private PlaceholderRenderer() {}

    /**
     * 渲染模板
     *
     * @param template 模板文本（含 {key} 占位符）
     * @param vars 变量表
     * @return 渲染后的文本
     */
    public static String render(String template, Map<String, String> vars)
    {
        if (StringUtils.isEmpty(template) || vars == null || vars.isEmpty())
        {
            return template;
        }
        String result = template;
        for (Map.Entry<String, String> entry : vars.entrySet())
        {
            if (entry.getKey() == null)
            {
                continue;
            }
            String value = entry.getValue() == null ? "" : entry.getValue();
            result = result.replace("{" + entry.getKey() + "}", value);
        }
        return result;
    }
}
