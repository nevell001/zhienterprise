package com.zhi.framework.config;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.zhi.common.exception.SecurityConfigValidationException;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/**
 * 启动期安全配置校验单元测试。
 *
 * <p>这个类决定了"生产环境缺凭据就直接拒绝启动"还是"只告警放行"，是防止弱配置上线的最后一道闸；
 * 开发环境必须只告警，否则本地无法起服务。</p>
 */
class SecurityConfigValidatorTest
{
    /** 64 个字符的合法 JWT 密钥 */
    private static final String STRONG_SECRET = repeat('k', 64);

    private static String repeat(char c, int n)
    {
        return String.valueOf(c).repeat(n);
    }

    private SecurityConfigValidator validator(String profile, String tokenSecret, String druidPassword,
            String redisPassword, String dbPassword)
    {
        SecurityConfigValidator validator = new SecurityConfigValidator();
        ReflectionTestUtils.setField(validator, "activeProfile", profile);
        ReflectionTestUtils.setField(validator, "tokenSecret", tokenSecret);
        ReflectionTestUtils.setField(validator, "druidUsername", "admin");
        ReflectionTestUtils.setField(validator, "druidPassword", druidPassword);
        ReflectionTestUtils.setField(validator, "redisPassword", redisPassword);
        ReflectionTestUtils.setField(validator, "dbPassword", dbPassword);
        ReflectionTestUtils.setField(validator, "mysqlRootPassword", "root-secret-strong");
        ReflectionTestUtils.setField(validator, "validationEnabled", true);
        return validator;
    }

    private SecurityConfigValidator productionDefaults()
    {
        return validator("prod", STRONG_SECRET, "druid-secret", "redis-secret", "db-secret-strong");
    }

    @Test
    void productionWithCompleteCredentialsStarts()
    {
        assertThatCode(productionDefaults()::validateSecurityConfiguration).doesNotThrowAnyException();
    }

    @Test
    void productionProfileIsMatchedCaseInsensitively()
    {
        SecurityConfigValidator validator = validator("Production", "", "", "", "");

        assertThatExceptionOfType(SecurityConfigValidationException.class)
                .isThrownBy(validator::validateSecurityConfiguration);
    }

    @Test
    void productionWithoutAnyCredentialBlocksStartup()
    {
        SecurityConfigValidator validator = validator("prod", "", "", "", "");

        assertThatExceptionOfType(SecurityConfigValidationException.class)
                .isThrownBy(validator::validateSecurityConfiguration)
                .withMessageContaining("生产环境安全配置验证失败");
    }

    @Test
    void developmentOnlyWarnsSoLocalStartupStillWorks()
    {
        SecurityConfigValidator validator = validator("dev", "", "", "", "");

        assertThatCode(validator::validateSecurityConfiguration).doesNotThrowAnyException();
    }

    @Test
    void blankProfileFallsBackToDevelopmentSemantics()
    {
        SecurityConfigValidator validator = validator("", "", "", "", "");

        assertThatCode(validator::validateSecurityConfiguration).doesNotThrowAnyException();
    }

    @Test
    void whitespaceOnlySecretCountsAsMissing()
    {
        SecurityConfigValidator validator = validator("prod", "   ", "druid-secret", "redis-secret",
                "db-secret-strong");

        assertThatExceptionOfType(SecurityConfigValidationException.class)
                .isThrownBy(validator::validateSecurityConfiguration);
    }

    @Test
    void unresolvedPlaceholderIsTreatedAsMissingSecret()
    {
        SecurityConfigValidator validator = validator("prod", "#{null}", "druid-secret", "redis-secret",
                "db-secret-strong");

        assertThatExceptionOfType(SecurityConfigValidationException.class)
                .isThrownBy(validator::validateSecurityConfiguration);
    }

    @Test
    void shortJwtSecretIsAcceptedInDevButRejectedInProduction()
    {
        String weak = repeat('s', 32);

        assertThatCode(validator("dev", weak, "druid-secret", "redis-secret", "db-secret-strong")
                ::validateSecurityConfiguration).doesNotThrowAnyException();
        assertThatExceptionOfType(SecurityConfigValidationException.class)
                .isThrownBy(validator("prod", weak, "druid-secret", "redis-secret", "db-secret-strong")
                        ::validateSecurityConfiguration);
    }

    @Test
    void missingDruidOrRedisPasswordBlocksProductionIndependently()
    {
        assertThatExceptionOfType(SecurityConfigValidationException.class).isThrownBy(
                validator("prod", STRONG_SECRET, "", "redis-secret", "db-secret-strong")
                        ::validateSecurityConfiguration);
        assertThatExceptionOfType(SecurityConfigValidationException.class).isThrownBy(
                validator("prod", STRONG_SECRET, "druid-secret", "", "db-secret-strong")
                        ::validateSecurityConfiguration);
    }

    @Test
    void weakDatabasePasswordBlocksProductionOnly()
    {
        for (String weak : new String[] { "root", "Password", "123456", "ADMIN", "12345678", "abc" })
        {
            assertThatExceptionOfType(SecurityConfigValidationException.class).as("password=%s", weak)
                    .isThrownBy(validator("prod", STRONG_SECRET, "druid-secret", "redis-secret", weak)
                            ::validateSecurityConfiguration);
        }
        // 同一个弱密码在开发环境不拦启动：本地库常用 root
        assertThatCode(validator("dev", STRONG_SECRET, "druid-secret", "redis-secret", "root")
                ::validateSecurityConfiguration).doesNotThrowAnyException();
    }

    @Test
    void validationCanBeExplicitlyDisabledForEmergencyStartup()
    {
        SecurityConfigValidator validator = validator("prod", "", "", "", "");
        ReflectionTestUtils.setField(validator, "validationEnabled", false);

        assertThatCode(validator::validateSecurityConfiguration).doesNotThrowAnyException();
    }

    @Test
    void failureMessageNeverContainsTheConfiguredSecrets()
    {
        String dbPassword = "Sup3r-Secret-Db-Pw";
        SecurityConfigValidator validator = validator("prod", "", "druid-secret", "redis-secret", dbPassword);

        assertThatExceptionOfType(SecurityConfigValidationException.class)
                .isThrownBy(validator::validateSecurityConfiguration)
                .withMessageNotContaining(dbPassword)
                .withMessageNotContaining("druid-secret")
                .withMessageNotContaining("redis-secret");
    }

    /**
     * 照抄模板得到的「长但不安全」密钥必须被当作未配置。
     *
     * <p>旧逻辑只查 5 个常见弱口令 + 长度 &lt; 8，而 {@code .env.example} 的占位串长达 25~96 字符，
     * 于是 {@code cp .env.example .env} 起 prod 会得到「安全校验通过」的假信号 ——
     * JWT 密钥公开在仓库里等于任何人都能自签超管令牌。</p>
     */
    @Test
    void templatePlaceholderSecretsBlockProduction()
    {
        for (String placeholder : new String[] { "your_strong_password_here",
                "your_very_long_and_secure_random_token_secret_key_at_least_64_characters_long_please_change_this",
                "ChangeMe123456", "REPLACE_WITH_YOUR_VALUE", "placeholder-secret-value-0001" })
        {
            // 作为数据库密码：长度达标，旧逻辑会放行
            assertThatExceptionOfType(SecurityConfigValidationException.class).as("dbPassword=%s", placeholder)
                    .isThrownBy(validator("prod", STRONG_SECRET, "druid-secret", "redis-secret", placeholder)
                            ::validateSecurityConfiguration);
            // 作为 JWT 密钥：长度达标（>=64 时走长度分支），也必须按未配置拦下
            assertThatExceptionOfType(SecurityConfigValidationException.class).as("token=%s", placeholder)
                    .isThrownBy(validator("prod", placeholder, "druid-secret", "redis-secret",
                            "db-secret-strong")::validateSecurityConfiguration);
        }
    }

    @Test
    void templatePlaceholdersOnlyWarnInDevelopment()
    {
        assertThatCode(validator("dev", "your_very_long_and_secure_random_token_secret_key_at_least_64_characters",
                "your_strong_druid_password_here", "your_strong_password_here", "your_strong_password_here")
                ::validateSecurityConfiguration).doesNotThrowAnyException();
    }

    /** DB_ROOT_PASSWORD 过去完全不在校验范围内，留空会把 MySQL root 建成空口令。 */
    @Test
    void missingMysqlRootPasswordBlocksProductionOnly()
    {
        SecurityConfigValidator production = productionDefaults();
        ReflectionTestUtils.setField(production, "mysqlRootPassword", "");
        assertThatExceptionOfType(SecurityConfigValidationException.class)
                .isThrownBy(production::validateSecurityConfiguration);

        SecurityConfigValidator placeholder = productionDefaults();
        ReflectionTestUtils.setField(placeholder, "mysqlRootPassword", "your_strong_root_password_here");
        assertThatExceptionOfType(SecurityConfigValidationException.class)
                .isThrownBy(placeholder::validateSecurityConfiguration);

        SecurityConfigValidator development = validator("dev", STRONG_SECRET, "druid-secret", "redis-secret",
                "db-secret-strong");
        ReflectionTestUtils.setField(development, "mysqlRootPassword", "");
        assertThatCode(development::validateSecurityConfiguration).doesNotThrowAnyException();
    }

    /** 回归护栏：真实强度值不得被占位识别误伤（含以 x 开头但不等于 xxx 的随机串）。 */
    @Test
    void realRandomSecretsAreNotMistakenForPlaceholders()
    {
        for (String secret : new String[] { "xu8QzLp2Vm7Yt0Rk4Nw1Bh6Sd3Fg9Ja5Ce7Ti2Ko4Ml8Qp1Zx6Vb9Nm3Jh7Sd4Fg2",
                "xKy7-mQ2pL8vN4tR6wZ1Bh5Sd3Fg9Ja0Ce7Ti2Ko4Ml8Qp1Zx6Vb9Nm3Jh7Sd4Fg2Kp" })
        {
            assertThatCode(validator("prod", secret, "druid-secret", "redis-secret", "db-secret-strong")
                    ::validateSecurityConfiguration).as("secret=%s", secret).doesNotThrowAnyException();
        }
    }

    /** 环境串写全拼 production 时同样要生效（历史上 profile 判定有四种写法）。 */
    @Test
    void productionSpellingVariantsAreAllEnforced()
    {
        assertThatExceptionOfType(SecurityConfigValidationException.class).isThrownBy(
                validator("production", "", "", "", "")::validateSecurityConfiguration);
        assertThatExceptionOfType(SecurityConfigValidationException.class).isThrownBy(
                validator("PROD", "", "", "", "")::validateSecurityConfiguration);
    }

    /**
     * {@code SPRING_PROFILES_ACTIVE=production} 即使密钥齐备也要阻断启动。
     *
     * <p>安全开关会按生产收紧，但仓库只有 {@code application-prod.yml}：环境名叫
     * {@code production} 时该文件不会被加载。实测这种实例仍在输出 SQL 绑定参数
     * （继承基线的 {@code mapper: debug}），{@code dev-print-code} 也回落基线 ——
     * 与其让它「看着安全、配置其实是开发档」，不如起不来。</p>
     */
    @Test
    void productionAliasWithoutProfileConfigBlocksStartupEvenWithFullCredentials()
    {
        assertThatExceptionOfType(SecurityConfigValidationException.class)
                .isThrownBy(validator("production", STRONG_SECRET, "druid-secret", "redis-secret",
                        "db-secret-strong")::validateSecurityConfiguration);

        // 换成有对应配置文件的环境名即可正常启动
        assertThatCode(validator("prod", STRONG_SECRET, "druid-secret", "redis-secret", "db-secret-strong")
                ::validateSecurityConfiguration).doesNotThrowAnyException();
    }
}
