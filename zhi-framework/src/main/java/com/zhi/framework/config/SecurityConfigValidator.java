package com.zhi.framework.config;

import java.util.regex.Pattern;

import com.zhi.common.exception.SecurityConfigValidationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

import jakarta.annotation.PostConstruct;

/**
 * 安全配置验证器
 * 在应用启动时验证关键安全配置，防止使用不安全的默认值
 *
 * @author ruoyi
 */
@Configuration
public class SecurityConfigValidator
{
    private static final Logger log = LoggerFactory.getLogger(SecurityConfigValidator.class);

    /**
     * 生成密钥命令常量
     */
    private static final String GENERATE_CMD_64 = "   生成命令：openssl rand -base64 64";
    private static final String GENERATE_CMD_32 = "   生成命令：openssl rand -base64 32";

    /**
     * 模板占位串特征。
     *
     * <p>{@code .env.example} 的密钥位现已留空，但存量部署里仍可能残留
     * {@code your_*} / {@code changeme} 这类从模板抄来的值。它们长度够长、不在弱口令表里，
     * 旧逻辑会判定「已设置」并放行启动 —— 等于把公开的模板密钥当成生产密钥用。这里统一识别为
     * 「未配置」，生产直接阻断。</p>
     */
    private static final Pattern PLACEHOLDER_PATTERN = Pattern
        .compile("(?i)^(your[_-]|change[_-]?me|replace[_-]?with|placeholder|example[_-]|todo[_-]?set"
            + "|secret[_-]?here|xxx+)");

    /**
     * JWT密钥
     */
    @Value("${token.secret:}")
    private String tokenSecret;

    /**
     * Druid监控用户名
     *
     * <p>取值顺序：Druid 官方属性路径（prod compose 通过
     * SPRING_DATASOURCE_DRUID_STATVIEWSERVLET_LOGIN_USERNAME 注入）→ 环境变量 DRUID_USERNAME。
     * 只读属性、不看环境变量时，手工部署（仅导出 .env）会在生产环境被误判为未配置而阻断启动。</p>
     */
    @Value("${spring.datasource.druid.stat-view-servlet.login-username:${DRUID_USERNAME:}}")
    private String druidUsername;

    /**
     * Druid监控密码
     */
    @Value("${spring.datasource.druid.stat-view-servlet.login-password:${DRUID_PASSWORD:}}")
    private String druidPassword;

    /**
     * Redis密码
     */
    @Value("${spring.redis.password:}")
    private String redisPassword;

    /**
     * 数据库密码
     */
    @Value("${spring.datasource.druid.master.password:}")
    private String dbPassword;

    /**
     * MySQL root 密码
     *
     * <p>应用自身不用它，但 {@code docker-compose.base.yml} 用它初始化 MySQL 并做健康检查、
     * {@code scripts/common.sh} 备份/恢复/升级都依赖它。此前完全不在校验范围内：留空时
     * MySQL 容器会被建成 root 空口令，脚本层才报「缺少 DB_ROOT_PASSWORD」，属于事后的运维故障。</p>
     */
    @Value("${DB_ROOT_PASSWORD:}")
    private String mysqlRootPassword;

    /**
     * 当前激活的配置环境
     */
    @Value("${spring.profiles.active:dev}")
    private String activeProfile;

    /**
     * 是否启用安全验证（可通过环境变量 SECURITY_VALIDATION_ENABLED=false 禁用）
     */
    @Value("${security.validation.enabled:true}")
    private boolean validationEnabled;

    /**
     * 在Bean初始化后执行安全配置验证
     */
    @PostConstruct
    public void validateSecurityConfiguration()
    {
        if (!validationEnabled)
        {
            log.warn("⚠️  安全配置验证已禁用。不建议在生产环境中禁用此功能！");
            return;
        }

        boolean isProduction = isProductionEnvironment();
        log.info("🔒 开始验证安全配置...");
        log.info("📍 当前环境: {}（按{}语义处理）", activeProfile, isProduction ? "生产" : "开发");

        boolean hasErrors = false;
        hasErrors |= validateTokenSecret(isProduction);
        hasErrors |= validateDruidPassword(isProduction);
        hasErrors |= validateRedisPassword(isProduction);
        hasErrors |= validateDatabasePassword(isProduction);
        hasErrors |= validateMysqlRootPassword(isProduction);
        hasErrors |= validateProdProfileHasConfigFile();

        log.info("🔒 安全配置验证完成");

        if (isProduction && hasErrors)
        {
            String errorMsg = "生产环境安全配置验证失败！应用启动已阻止。请检查上述错误并设置正确的环境变量。";
            log.error("🛑 {}", errorMsg);
            throw new SecurityConfigValidationException(errorMsg);
        }
    }

    /**
     * 验证JWT密钥
     */
    private boolean validateTokenSecret(boolean isProduction)
    {
        if (isMissingOrPlaceholder(tokenSecret))
        {
            if (isProduction)
            {
                log.error("❌ 安全错误：JWT密钥未设置或仍是模板占位值！");
                log.error("   解决方法：设置环境变量 R_TOKEN_SECRET");
                log.error(GENERATE_CMD_64);
                return true;
            }
            else
            {
                log.warn("⚠️  JWT密钥未设置或仍是模板占位值（开发环境）");
                log.warn("   建议设置环境变量 R_TOKEN_SECRET");
                log.warn(GENERATE_CMD_64);
                return false;
            }
        }
        else if (tokenSecret.length() < 64)
        {
            log.warn("⚠️  JWT密钥长度不足（当前：{} 字符，建议至少 64 字符）", tokenSecret.length());
            return isProduction;
        }
        else
        {
            log.info("✅ JWT密钥：已设置且长度符合要求（{} 字符）", tokenSecret.length());
            return false;
        }
    }

    /**
     * 验证Druid监控密码
     */
    private boolean validateDruidPassword(boolean isProduction)
    {
        if (isMissingOrPlaceholder(druidPassword))
        {
            if (isProduction)
            {
                log.error("❌ 安全错误：Druid监控密码未设置或仍是模板占位值！");
                log.error("   解决方法：设置环境变量 DRUID_PASSWORD");
                log.error(GENERATE_CMD_32);
                return true;
            }
            else
            {
                log.warn("⚠️  Druid监控密码未设置或仍是模板占位值（开发环境）");
                log.warn("   建议设置环境变量 DRUID_PASSWORD");
                log.warn(GENERATE_CMD_32);
                return false;
            }
        }
        else
        {
            log.info("✅ Druid监控密码：已设置");
            return false;
        }
    }

    /**
     * 验证Redis密码
     */
    private boolean validateRedisPassword(boolean isProduction)
    {
        if (isMissingOrPlaceholder(redisPassword))
        {
            if (isProduction)
            {
                log.error("❌ 安全错误：Redis密码未设置或仍是模板占位值！");
                log.error("   解决方法：设置环境变量 REDIS_PASSWORD");
                log.error(GENERATE_CMD_32);
                return true;
            }
            else
            {
                log.warn("⚠️  Redis密码未设置或仍是模板占位值（开发环境）");
                log.warn("   建议设置环境变量 REDIS_PASSWORD");
                log.warn(GENERATE_CMD_32);
                return false;
            }
        }
        else
        {
            log.info("✅ Redis密码：已设置");
            return false;
        }
    }

    /**
     * 验证数据库密码
     */
    private boolean validateDatabasePassword(boolean isProduction)
    {
        if (isMissingOrPlaceholder(dbPassword))
        {
            log.error("❌ 数据库密码未设置或仍是模板占位值！");
            log.error("   解决方法：设置环境变量 DB_PASSWORD");
            return true;
        }
        else if (isProduction && isInsecurePassword(dbPassword))
        {
            log.error("❌ 安全错误：数据库密码使用了不安全的默认值！");
            log.error("   检测到的密码：{}", maskPassword(dbPassword));
            log.error("   解决方法：设置强密码环境变量 DB_PASSWORD");
            return true;
        }
        else
        {
            log.info("✅ 数据库密码：已设置");
            return false;
        }
    }

    /**
     * 判断是否为生产环境
     */
    private boolean isProductionEnvironment()
    {
        // 交给 AppEnv：prod / production 之外的无法识别环境名也按生产语义收紧
        return AppEnv.isProduction(activeProfile);
    }

    /**
     * 验证 MySQL root 密码（生产必填）
     */
    private boolean validateMysqlRootPassword(boolean isProduction)
    {
        if (isMissingOrPlaceholder(mysqlRootPassword))
        {
            if (isProduction)
            {
                log.error("❌ 安全错误：MySQL root密码未设置或仍是模板占位值！");
                log.error("   该值用于 MySQL 容器初始化与健康检查，留空会把 root 建成空口令，");
                log.error("   并使备份/恢复/升级脚本失败（scripts/common.sh 要求它存在）。");
                log.error("   解决方法：设置环境变量 DB_ROOT_PASSWORD");
                log.error(GENERATE_CMD_32);
                return true;
            }
            else
            {
                log.warn("⚠️  MySQL root密码未设置或仍是模板占位值（开发环境）");
                log.warn("   建议设置环境变量 DB_ROOT_PASSWORD");
                log.warn(GENERATE_CMD_32);
                return false;
            }
        }
        else
        {
            log.info("✅ MySQL root密码：已设置");
            return false;
        }
    }

    /**
     * 按生产语义处理时，必须真的激活带生产配置文件的 {@code prod} profile。
     *
     * <p>仓库只有 {@code application-prod.yml}。把它改成 {@code production} 后，安全开关按生产收紧
     * （CSRF 同源校验生效、Swagger/Actuator 调试端点不再匿名放行），但 {@code application-prod.yml}
     * 里的连接池上限、SQL 参数日志关闭、上传上限、{@code dev-print-code=false} 一概不加载 ——
     * 实测该状态下日志仍在输出 SQL 绑定参数（含 SMTP 授权码路径上的语句）。
     * 这种「一半生产一半开发」的状态必须显式失败，而不是静默运行。</p>
     */
    private boolean validateProdProfileHasConfigFile()
    {
        if (!AppEnv.isProductionWithoutProdConfig(activeProfile))
        {
            return false;
        }
        log.error("❌ 配置错误：当前环境名 {} 按生产语义处理，但不存在 application-{}.yml，"
                + "生产配置（连接池上限 / SQL 日志关闭 / 上传上限 / 验证码不落日志）不会生效。",
            maskProfile(activeProfile), maskProfile(activeProfile));
        log.error("   解决方法：把 SPRING_PROFILES_ACTIVE 设为 prod；"
            + "确需自定义环境名时，请另建同名 application-<profile>.yml 再启动。");
        return true;
    }

    /** profile 名不是密钥，但日志里仍做基础收敛，避免把奇怪的整串环境名原样打进日志 */
    private String maskProfile(String profile)
    {
        if (profile == null || profile.trim().isEmpty())
        {
            return "[empty]";
        }
        String value = profile.trim();
        return value.length() > 32 ? value.substring(0, 32) + "…" : value;
    }

    /**
     * 未设置、全空白、未解析的占位符或模板示例值，一律按「未配置」处理
     */
    private boolean isMissingOrPlaceholder(String value)
    {
        if (value == null)
        {
            return true;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() || "#{null}".equals(trimmed) || isPlaceholderSecret(trimmed);
    }

    /**
     * 是否为照抄 {@code .env.example} 留下的占位密钥
     */
    private boolean isPlaceholderSecret(String value)
    {
        return value != null && PLACEHOLDER_PATTERN.matcher(value).find();
    }

    /**
     * 检查是否为不安全的密码
     */
    private boolean isInsecurePassword(String password)
    {
        if (password == null || password.isEmpty())
        {
            return true;
        }

        // 模板占位串长度往往达标但完全公开，必须先于长度判定拦掉
        if (isPlaceholderSecret(password))
        {
            return true;
        }

        // 检查常见的弱密码
        String[] weakPasswords = {"root", "password", "123456", "admin", "12345678"};
        for (String weak : weakPasswords)
        {
            if (weak.equalsIgnoreCase(password))
            {
                return true;
            }
        }

        // 检查密码长度
        return password.length() < 8;
    }

    /**
     * 掩码密码（用于日志输出）
     */
    private String maskPassword(String password)
    {
        if (password == null || password.isEmpty())
        {
            return "[empty]";
        }
        int length = password.length();
        if (length <= 2)
        {
            return "**";
        }
        return password.substring(0, 2) + "****" + password.substring(length - 1);
    }
}
