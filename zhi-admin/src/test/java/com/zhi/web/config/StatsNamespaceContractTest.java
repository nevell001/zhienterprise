package com.zhi.web.config;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.security.access.prepost.PreAuthorize;

import com.zhi.system.controller.StatisticsController;

/**
 * 统计接口只允许一个后台前缀。
 *
 * <p>同一批统计能力此前分处三个前缀、两个模块：{@code /statistics}（zhi-system）、
 * {@code /system-stats}（zhi-admin）与匿名的 {@code /api/stats}。前两个还共用同一个权限串
 * {@code statistics:overview:list}，字段靠同时写 {@code viewCount} 与 {@code totalViews} 兼容，
 * 前端一个 api 文件必须知道三种前缀。现在概览并入 {@code /statistics}。</p>
 */
class StatsNamespaceContractTest
{
    @Test
    @DisplayName("概览端点已并入 /statistics 且需要概览权限")
    void overviewLivesUnderStatisticsNamespace()
    {
        RequestMapping classMapping = AnnotatedElementUtils.findMergedAnnotation(StatisticsController.class,
            RequestMapping.class);
        assertNotNull(classMapping);
        assertTrue(List.of(classMapping.value()).contains("/statistics"));

        Method overview = null;
        for (Method method : StatisticsController.class.getDeclaredMethods())
        {
            GetMapping get = AnnotatedElementUtils.findMergedAnnotation(method, GetMapping.class);
            if (get != null && List.of(get.value()).contains("/overview"))
            {
                overview = method;
            }
        }
        assertNotNull(overview, "StatisticsController 应提供 GET /overview");
        assertNotNull(AnnotatedElementUtils.findMergedAnnotation(overview, PreAuthorize.class),
            "概览端点必须有权限注解");
    }

    @Test
    @DisplayName("不再有 /system-stats 控制器，也不再有第二份概览实现")
    void legacySystemStatsControllerIsGone()
    {
        List<String> leftovers = new ArrayList<>();
        for (String candidate : List.of("com.zhi.web.controller.statistics.SystemStatsController"))
        {
            try
            {
                leftovers.add(Class.forName(candidate).getSimpleName());
            }
            catch (ClassNotFoundException expected)
            {
                // 期望它已经不存在
            }
        }
        assertTrue(leftovers.isEmpty(), "以下重复概览控制器仍然存在：" + leftovers);
    }
}
