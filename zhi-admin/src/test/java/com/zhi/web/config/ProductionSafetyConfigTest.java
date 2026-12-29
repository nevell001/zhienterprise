package com.zhi.web.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 生产配置防线守卫测试。
 *
 * <p>这些配置项一旦回退，表现是"开发好好的、生产才炸"（验证码不发信、上传 413、
 * 后端被直连绕过限流），所以用测试钉住。</p>
 */
class ProductionSafetyConfigTest {

    private static Map<String, Object> loadYaml(Path path) throws IOException {
        try (InputStream in = Files.newInputStream(path)) {
            return new Yaml().load(in);
        }
    }

    /** 读取经 Maven 过滤后的 classpath 配置（源码里的 @app.version@ 占位符不是合法 YAML） */
    private static Map<String, Object> loadFilteredYaml(String resource) throws IOException {
        try (InputStream in = ProductionSafetyConfigTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(in, "classpath 缺少 " + resource);
            return new Yaml().load(in);
        }
    }

    private static Path repoFile(String relative) {
        // 测试运行目录是模块目录（zhi-admin），仓库根在上一级
        Path fromModule = Path.of("..", relative);
        return Files.exists(fromModule) ? fromModule : Path.of(relative);
    }

    @Test
    @DisplayName("生产环境必须关闭验证码打印到日志（否则不发邮件且跳过 IP 限流）")
    void prodProfileDisablesDevPrintCode() throws IOException {
        Map<String, Object> yaml = loadFilteredYaml("application-prod.yml");
        Object emailCode = yaml.get("email-code");
        assertNotNull(emailCode, "application-prod.yml 必须显式声明 email-code 段");
        assertEquals(Boolean.FALSE, ((Map<?, ?>) emailCode).get("dev-print-code"),
            "生产环境 dev-print-code 必须为 false");
    }

    @Test
    @DisplayName("Druid 连接池与 Tomcat 线程数匹配，且从环境变量读取而非写死 20")
    @SuppressWarnings("unchecked")
    void druidPoolIsAlignedWithTomcatAndEnvTemplate() throws IOException {
        Map<String, Object> yaml = loadFilteredYaml("application.yml");
        Map<String, Object> spring = (Map<String, Object>) yaml.get("spring");
        Map<String, Object> datasource = (Map<String, Object>) spring.get("datasource");
        Map<String, Object> druid = (Map<String, Object>) datasource.get("druid");
        // 数据源实际绑定前缀是 spring.datasource.druid.master（见 DruidConfig）
        Map<String, Object> master = (Map<String, Object>) druid.get("master");
        assertEquals("${DB_POOL_MAX_ACTIVE:50}", master.get("max-active"));
        assertEquals("${DB_POOL_MAX_WAIT:5000}", master.get("max-wait"));
        assertEquals("${DB_POOL_INITIAL_SIZE:5}", master.get("initial-size"));
        assertEquals("${DB_POOL_MIN_IDLE:5}", master.get("min-idle"));

        Map<String, Object> server = (Map<String, Object>) yaml.get("server");
        Map<String, Object> tomcat = (Map<String, Object>) server.get("tomcat");
        Map<String, Object> threads = (Map<String, Object>) tomcat.get("threads");
        assertEquals(200, threads.get("max"));

        String envExample = Files.readString(repoFile(".env.example"));
        assertTrue(envExample.contains("DB_POOL_MAX_ACTIVE=50"));
        assertTrue(envExample.contains("DB_POOL_MAX_WAIT=5000"));
        assertTrue(envExample.contains("ARTICLE_REVISION_MAX_COUNT=20"));
        assertTrue(envExample.contains("ARTICLE_REVISION_MAX_AGE_DAYS=180"));
    }

    /**
     * 跨文件配置契约（行为覆盖不到：这里断言的是两份 yml 合并后的最终生效值）。
     * Spring 按 key 合并 profile，基础 application.yml 里的
     * {@code logging.level.com.zhi.system.mapper: debug} 会被 prod 继承，
     * 于是生产日志会把 SQL 绑定参数原样写出——SMTP 授权码、邮箱验证码都在这条路径上。
     */
    @Test
    @DisplayName("生产必须显式关掉 SQL 参数日志，不能继承基础配置的 mapper debug")
    void prodProfileDoesNotInheritSqlParameterLogging() throws IOException {
        Map<String, Object> merged = new java.util.HashMap<>(logLevels(loadFilteredYaml("application.yml")));
        logLevels(loadFilteredYaml("application-prod.yml")).forEach(merged::put);

        String mapperLevel = String.valueOf(merged.get("com.zhi.system.mapper"));
        assertTrue("info".equals(mapperLevel) || "warn".equals(mapperLevel) || "error".equals(mapperLevel),
            "生产环境 com.zhi.system.mapper 日志级别必须 >= info，否则 SQL 参数（含 SMTP 授权码、验证码）会明文进日志：实际 "
                + mapperLevel);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> logLevels(Map<String, Object> yaml) {
        Object logging = yaml.get("logging");
        return logging == null ? Map.of() : (Map<String, Object>) ((Map<String, Object>) logging).getOrDefault("level", Map.of());
    }

    @Test
    @DisplayName("生产 compose 的 zhi-admin 必须通过 env_file 注入 .env")
    void prodComposeInjectsDotEnvIntoAdmin() throws IOException {
        Map<String, Object> compose = loadYaml(repoFile("docker-compose.prod.yml"));
        Map<?, ?> services = (Map<?, ?>) compose.get("services");
        assertNotNull(services);
        Map<?, ?> admin = (Map<?, ?>) services.get("zhi-admin");
        assertNotNull(admin, "docker-compose.prod.yml 缺少 zhi-admin 服务");
        assertNotNull(admin.get("env_file"),
            "zhi-admin 必须带 env_file: .env，否则 MAIL_*/EMAIL_CODE_*/上传上限等变量在生产全为空值");
    }

    @Test
    @DisplayName("生产后端不得直接暴露到公网端口（应绑定 127.0.0.1，对外走 nginx）")
    void prodComposeDoesNotPublishAdminPublicly() throws IOException {
        Map<String, Object> compose = loadYaml(repoFile("docker-compose.prod.yml"));
        Map<?, ?> services = (Map<?, ?>) compose.get("services");
        Map<?, ?> admin = (Map<?, ?>) services.get("zhi-admin");
        Object ports = admin.get("ports");
        assertNotNull(ports, "zhi-admin 应显式声明端口绑定");
        boolean loopbackOnly = ports.toString().contains("127.0.0.1:8080");
        assertTrue(loopbackOnly,
            "zhi-admin 端口应绑定 127.0.0.1:8080，否则可绕过 nginx 直连后端，限流与审计全部失效：实际 " + ports);
    }

    /**
     * 模板密钥位必须留空。
     *
     * <p>只要模板里写着 {@code your_strong_password_here} 这类示例串，
     * {@code cp .env.example .env} 起生产就会得到「安全配置校验通过」的假信号：
     * 这些值长度达标、不在弱口令表里，而 JWT 密钥是公开在仓库中的。留空后生产会直接阻断，
     * 运维必须显式生成真实密钥。</p>
     */
    @Test
    @DisplayName("模板密钥位留空，避免照抄模板等于通过生产安全校验")
    void envTemplateSecretSlotsAreBlank() throws IOException {
        Map<String, String> entries = new java.util.HashMap<>();
        for (String line : Files.readAllLines(repoFile(".env.example"))) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            int eq = trimmed.indexOf('=');
            if (eq > 0) {
                entries.put(trimmed.substring(0, eq).trim(), trimmed.substring(eq + 1).trim());
            }
        }

        for (String key : new String[] { "DB_PASSWORD", "DB_ROOT_PASSWORD", "REDIS_PASSWORD", "R_TOKEN_SECRET",
                "DRUID_PASSWORD", "MAIL_PASSWORD", "INIT_ADMIN_PASSWORD" }) {
            assertTrue(entries.containsKey(key), ".env.example 缺少密钥位 " + key + "（应保留键名并留空）");
            assertEquals("", entries.get(key), ".env.example 的 " + key + " 必须是空值，不能放可直接通过校验的示例串");
        }
    }
}
