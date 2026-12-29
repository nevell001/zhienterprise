package com.zhi.framework.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 环境判定的唯一入口。
 *
 * <p>回归护栏：曾经 {@code SecurityConfig}/{@code CsrfOriginFilter} 用 {@code "prod".equals()}、
 * {@code ResourcesConfig} 用 {@code contains("prod")}、{@code SecurityConfigValidator} 认
 * {@code production}。把 profile 写成 {@code production} 时，密钥校验按生产收紧，但 CSRF 同源校验
 * 被跳过、Swagger 与 Actuator 调试端点按「非生产」匿名放行 —— 收紧与放开同时发生且不报错。</p>
 */
class AppEnvTest
{
    @Test
    @DisplayName("生产别名一律按生产语义")
    void productionAliasesAreProduction()
    {
        for (String profile : new String[] { "prod", "PROD", "production", "Production", "PRODUCTION" })
        {
            assertTrue(AppEnv.isProduction(profile), profile + " 应按生产处理");
        }
    }

    @Test
    @DisplayName("开发别名保持开发语义，本地裸跑仍可起服务")
    void developmentAliasesStayDevelopment()
    {
        for (String profile : new String[] { "dev", "develop", "local", "test", "dev,local", "  dev  " })
        {
            assertFalse(AppEnv.isProduction(profile), profile + " 应按开发处理");
        }
        // 未显式指定 profile（裸 mvn spring-boot:run）：保持开发语义
        assertFalse(AppEnv.isProduction(null));
        assertFalse(AppEnv.isProduction(""));
        assertFalse(AppEnv.isProduction("   "));
    }

    /** fail-closed：无法识别的环境名按生产处理，宁可多要权限也不暴露调试端点 */
    @Test
    @DisplayName("未知或拼错的环境名按生产收紧")
    void unknownProfilesFallBackToProduction()
    {
        for (String profile : new String[] { "staging", "release", "prd", "prod-", "pre" })
        {
            assertTrue(AppEnv.isProduction(profile), profile + " 未登记，应按生产处理");
        }
        // 混入未知名字的组合同样按生产处理
        assertTrue(AppEnv.isProduction("dev,metrics"));
        assertTrue(AppEnv.isProduction("prod,metrics"));
    }

    @Test
    @DisplayName("显式生产判定不含「未知即生产」的推断")
    void explicitProductionIgnoresUnknownNames()
    {
        assertTrue(AppEnv.isExplicitProduction("prod"));
        assertTrue(AppEnv.isExplicitProduction("dev,production"));
        assertFalse(AppEnv.isExplicitProduction("staging"));
        assertFalse(AppEnv.isExplicitProduction(null));
        assertFalse(AppEnv.isExplicitProduction("dev"));
    }

    /**
     * 仓库只有 {@code application-prod.yml}。按生产语义处理却没激活 {@code prod} 时，
     * 生产配置（连接池上限 / SQL 日志关闭 / 上传上限 / 验证码不落日志）一概不生效，
     * 必须被识别出来 —— 否则实例处在「一半生产一半开发」的状态却毫无提示。
     */
    @Test
    @DisplayName("生产别名缺对应配置文件时须被识别")
    void productionAliasWithoutConfigFileIsDetected()
    {
        assertTrue(AppEnv.isProductionWithoutProdConfig("production"),
            "production 按生产处理，但没有 application-production.yml");
        assertTrue(AppEnv.isProductionWithoutProdConfig("staging"));
        assertTrue(AppEnv.isProductionWithoutProdConfig("production,extra"));

        assertFalse(AppEnv.isProductionWithoutProdConfig("prod"));
        assertFalse(AppEnv.isProductionWithoutProdConfig("prod,metrics"));
        assertFalse(AppEnv.isProductionWithoutProdConfig("dev"));
        assertFalse(AppEnv.isProductionWithoutProdConfig(null));
        assertFalse(AppEnv.isProductionWithoutProdConfig(""));
    }
}
