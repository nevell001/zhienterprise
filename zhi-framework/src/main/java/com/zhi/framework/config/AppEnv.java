package com.zhi.framework.config;

import java.util.List;
import java.util.Locale;

/**
 * 环境语义的唯一判定入口。
 *
 * <p>此前「是否生产」在四个地方各写一遍：{@code SecurityConfig} 与 {@code CsrfOriginFilter} 用
 * {@code "prod".equals(profile)}、{@code ResourcesConfig} 用 {@code contains("prod")}、
 * {@code SecurityConfigValidator} 用 {@code prod|production} 忽略大小写。写法不同就会分叉：
 * 把 {@code SPRING_PROFILES_ACTIVE} 设成 {@code production}（很常见的拼法）时，密钥校验按生产收紧，
 * 而 CSRF 同源校验被整段跳过、Swagger 与 {@code /manage/actuator/env|configprops|metrics/**}
 * 按「非生产」匿名放行 —— 收紧与放开同时发生，且没有任何报错。</p>
 *
 * <p>本类把判定收敛成一个函数，并且<b>无法识别的环境名一律按生产处理</b>（fail-closed）：
 * 配错环境时最坏是多要一些权限，而不是把调试端点暴露出去。</p>
 */
public final class AppEnv
{
    /** 明确按开发语义处理的环境名，其余非空值都按生产/受限语义处理 */
    private static final List<String> DEVELOPMENT_PROFILES = List.of("dev", "develop", "local", "test");

    /** 生产环境名（含历史别名），与 application-{profile}.yml 的命名保持一致 */
    private static final List<String> PRODUCTION_PROFILES = List.of("prod", "production");

    /**
     * 存在 profile 专属配置文件的名字。
     *
     * <p>仓库只有 {@code application-prod.yml}：连接池上限、SQL 参数日志关闭、multipart 上限、
     * Swagger 关闭、{@code dev-print-code=false} 等「生产收紧」项全部挂在这个文件上。
     * 把 profile 写成 {@code production} 时 Spring 找不到 {@code application-production.yml}，
     * 于是这些设置一律不生效，而安全开关（CSRF / 调试端点 / 密钥校验）却按生产处理 ——
     * 两边不同步比两边都松更危险，因为它看起来是安全的。</p>
     */
    private static final String CONFIGURED_PRODUCTION_PROFILE = "prod";

    private AppEnv()
    {
    }

    /**
     * 判断给定的 {@code spring.profiles.active} 是否应按生产语义处理。
     *
     * <p>支持逗号分隔的多 profile（如 {@code prod,metrics}）：只要出现一个非开发环境名就按生产处理。</p>
     *
     * @param profiles {@code spring.profiles.active} 原始值，可能为 null 或空
     * @return true 表示按生产语义（收紧 CSRF / 关闭调试端点 / 强制密钥校验）
     */
    public static boolean isProduction(String profiles)
    {
        if (profiles == null || profiles.trim().isEmpty())
        {
            // 未显式指定 profile：本地裸跑场景，保持开发语义（否则 mvn spring-boot:run 无法起服务）
            return false;
        }
        for (String token : profiles.split(","))
        {
            String profile = token.trim().toLowerCase(Locale.ROOT);
            if (profile.isEmpty())
            {
                continue;
            }
            if (!DEVELOPMENT_PROFILES.contains(profile))
            {
                // 含 prod/production 与一切无法识别的名字（staging、release、拼错的 prd）
                return true;
            }
        }
        return false;
    }

    /**
     * 是否为显式声明的生产环境名，用于启动日志与文档，不含「未知即生产」的推断
     */
    public static boolean isExplicitProduction(String profiles)
    {
        if (profiles == null)
        {
            return false;
        }
        for (String token : profiles.split(","))
        {
            if (PRODUCTION_PROFILES.contains(token.trim().toLowerCase(Locale.ROOT)))
            {
                return true;
            }
        }
        return false;
    }

    /**
     * 按生产语义运行、却没有激活带生产配置文件的 {@code prod} profile。
     *
     * <p>典型场景是 {@code SPRING_PROFILES_ACTIVE=production}（或少见的拼写错误）：
     * 判定上是生产，实际加载的仍是开发基线配置。</p>
     *
     * @param profiles {@code spring.profiles.active} 原始值
     * @return true 表示存在「按生产处理但缺生产配置」的不一致，应阻断启动
     */
    public static boolean isProductionWithoutProdConfig(String profiles)
    {
        if (!isProduction(profiles))
        {
            return false;
        }
        for (String token : profiles.split(","))
        {
            if (CONFIGURED_PRODUCTION_PROFILE.equals(token.trim().toLowerCase(Locale.ROOT)))
            {
                return false;
            }
        }
        return true;
    }
}
