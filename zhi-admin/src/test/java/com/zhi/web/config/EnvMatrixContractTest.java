package com.zhi.web.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 环境变量矩阵的双向对账。
 *
 * <p>配置的真相源一度散落在五处：{@code .env.example}、{@code application*.yml} 的占位符、
 * 三套 compose 的 {@code environment:}、{@code scripts/*.sh}、Java 里的 {@code @Value}。
 * 任何一处漂移都不会有测试报警，表现是「改了 .env 里的某个值，系统毫无反应」——
 * 而运维有理由相信它是生效的。审计时实测模板 55 个键里有 14 个在仓库中零消费点，
 * 其中 {@code NGINX_HOST}（nginx.conf 把 server_name 写死成 localhost）、
 * {@code REDIS_DATABASE}（{@code spring.redis.url} 优先级更高）、5 个 {@code OSS_*}
 * （根本没有对象存储实现）最容易造成误判。</p>
 *
 * <p>本测试钉住两个方向：</p>
 * <ol>
 *   <li>模板里每个键都必须有真实消费点（yml 占位符 / compose / 脚本 / Java / 前端 VITE_）；</li>
 *   <li>yml 与 compose 里引用的每个占位符都必须出现在模板中，否则用户不知道该设它。</li>
 * </ol>
 */
class EnvMatrixContractTest
{
    private static final Path TEMPLATE = Path.of("..", ".env.example");

    private static final Pattern KEY_LINE = Pattern.compile("^([A-Z][A-Z0-9_]*)=");

    /** ${VAR} / ${VAR:default} / ${VAR:-default} */
    private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{([A-Z][A-Z0-9_]*)(?::[-]?[^}]*)?\\}");

    /** compose 里直接写死的 environment 键名 */
    private static final Pattern COMPOSE_ENV_KEY = Pattern.compile("^\\s{4,}([A-Z][A-Z0-9_]*):", Pattern.MULTILINE);

    /** Shell 里的 $VAR / ${VAR} */
    private static final Pattern SHELL_VAR = Pattern.compile("\\$\\{?([A-Z][A-Z0-9_]*)\\}?");

    /** Java 里的 @Value("${VAR...}") 与 System.getenv("VAR") */
    private static final Pattern JAVA_VAR = Pattern.compile("(?:\\$\\{|getenv\\(\")([A-Z][A-Z0-9_]*)");

    /**
     * Spring Boot 松散绑定：这类变量不写占位符也会生效（SERVER_PORT → server.port）。
     * 它们合法，但必须在模板注释里说明「隐式生效」，否则和死键看起来一样。
     */
    private static final List<String> RELAXED_BINDING_PREFIXES = List.of("SERVER_", "SPRING_", "LOGGING_",
        "MANAGEMENT_");

    @Test
    @DisplayName("模板里的每个键都有消费点，没有设了不生效的假开关")
    void everyTemplateKeyIsConsumed() throws IOException
    {
        List<String> templateKeys = templateKeys();
        assertFalse(templateKeys.isEmpty(), "未能解析 .env.example");

        String yml = read(glob(Path.of("src", "main", "resources"), "application"));
        String compose = read(glob(Path.of(".."), "docker-compose"));
        String scripts = read(glob(Path.of("..", "scripts"), null));
        String dockerfile = Files.readString(Path.of("..", "Dockerfile-admin"));
        String javaSources = read(globJava());
        String ui = read(glob(Path.of("..", "zhi-ui", "src"), null));

        List<String> orphans = new ArrayList<>();
        for (String key : templateKeys)
        {
            if (isRelaxedBinding(key))
            {
                assertTrue(templateHasImplicitNote(key),
                    "隐式绑定键 " + key + " 必须在模板注释里说明它靠 Boot 松散绑定隐式生效，"
                        + "否则与设了没用的死键看起来完全一样");
                continue;
            }
            // 松散绑定的另一种写法：代码里读的是点分小写属性名（如 security.validation.enabled
            // 对应环境变量 SECURITY_VALIDATION_ENABLED），只看大写键名会把这种合法键误判成死键
            String dotted = key.toLowerCase(java.util.Locale.ROOT).replace('_', '.');
            boolean consumed = yml.contains("${" + key) || yml.contains(dotted) || javaSources.contains(dotted) || compose.contains("${" + key)
                || composeEnvDeclares(compose, key) || scripts.contains("$" + key)
                || scripts.contains("${" + key) || dockerfile.contains("${" + key)
                || dockerfile.contains("$" + key) || javaSources.contains("${" + key)
                || javaSources.contains("getenv(\"" + key + "\")")
                || (key.startsWith("VITE_") && ui.contains(key));
            if (!consumed)
            {
                orphans.add(key);
            }
        }

        assertTrue(orphans.isEmpty(),
            "以下 .env.example 键在仓库里没有任何消费点，设了也不会生效（要么接线要么删除）：" + orphans);
    }

    @Test
    @DisplayName("yml 与 compose 引用的占位符都在模板里，运维知道要设什么")
    void everyPlaceholderIsDocumented() throws IOException
    {
        Set<String> template = new LinkedHashSet<>(templateKeys());
        List<String> undocumented = new ArrayList<>();

        collect(Files.readString(Path.of("src", "main", "resources", "application.yml")), template, undocumented);
        try (Stream<Path> files = Files.list(Path.of("src", "main", "resources")))
        {
            for (Path p : files.filter(f -> f.getFileName().toString().startsWith("application"))
                .filter(f -> f.getFileName().toString().endsWith(".yml")).toList())
            {
                collect(Files.readString(p), template, undocumented);
            }
        }
        try (Stream<Path> files = Files.list(Path.of("..")))
        {
            for (Path p : files.filter(f -> f.getFileName().toString().startsWith("docker-compose"))
                .filter(f -> f.getFileName().toString().endsWith(".yml")).toList())
            {
                collect(Files.readString(p), template, undocumented);
            }
        }

        assertTrue(undocumented.isEmpty(),
            "以下变量被配置引用但没有写进 .env.example（用户不知道该设）：" + undocumented);
    }

    private void collect(String source, Set<String> template, List<String> undocumented)
    {
        Matcher m = PLACEHOLDER.matcher(source);
        while (m.find())
        {
            String key = m.group(1);
            if (!template.contains(key) && !undocumented.contains(key))
            {
                undocumented.add(key);
            }
        }
    }

    private boolean isRelaxedBinding(String key)
    {
        return RELAXED_BINDING_PREFIXES.stream().anyMatch(key::startsWith);
    }

    /** 隐式绑定键必须在模板里被明确标注为「隐式生效」或给出等价说明 */
    private boolean templateHasImplicitNote(String key) throws IOException
    {
        List<String> lines = Files.readAllLines(TEMPLATE);
        for (int i = 0; i < lines.size(); i++)
        {
            if (lines.get(i).trim().startsWith(key + "="))
            {
                for (int back = Math.max(0, i - 6); back < i; back++)
                {
                    String comment = lines.get(back);
                    if (comment.contains("隐式") || comment.contains("松散绑定"))
                    {
                        return true;
                    }
                }
                return false;
            }
        }
        return false;
    }

    private boolean composeEnvDeclares(String compose, String key)
    {
        Matcher m = COMPOSE_ENV_KEY.matcher(compose);
        while (m.find())
        {
            if (m.group(1).equals(key))
            {
                return true;
            }
        }
        return false;
    }

    private List<String> templateKeys() throws IOException
    {
        List<String> keys = new ArrayList<>();
        for (String line : Files.readAllLines(TEMPLATE))
        {
            // 必须用 find()：matches() 要求整行匹配，那样只有「值为空」的键（DB_PASSWORD=）
            // 会被解析出来，两个方向的判定都会因此失真。
            Matcher m = KEY_LINE.matcher(line.trim());
            if (m.find() && !keys.contains(m.group(1)))
            {
                keys.add(m.group(1));
            }
        }
        return keys;
    }

    private List<Path> glob(Path dir, String prefix) throws IOException
    {
        List<Path> out = new ArrayList<>();
        try (Stream<Path> walk = Files.list(dir))
        {
            for (Path p : walk.toList())
            {
                String name = p.getFileName().toString();
                if (!Files.isRegularFile(p))
                {
                    continue;
                }
                if (prefix == null)
                {
                    out.add(p);
                }
                else if (name.startsWith(prefix) && (name.endsWith(".yml") || name.endsWith(".sh")
                    || name.endsWith(".yml")))
                {
                    out.add(p);
                }
            }
        }
        return out;
    }

    private List<Path> globJava() throws IOException
    {
        List<Path> out = new ArrayList<>();
        for (String module : List.of("zhi-admin", "zhi-common", "zhi-framework", "zhi-system", "zhi-quartz",
            "zhi-generator"))
        {
            Path root = Path.of("..", module, "src", "main", "java");
            if (!Files.isDirectory(root))
            {
                continue;
            }
            try (Stream<Path> walk = Files.walk(root))
            {
                walk.filter(p -> p.toString().endsWith(".java")).forEach(out::add);
            }
        }
        return out;
    }

    private String read(List<Path> files)
    {
        StringBuilder sb = new StringBuilder();
        for (Path p : files)
        {
            try
            {
                sb.append(Files.readString(p)).append('\n');
            }
            catch (IOException e)
            {
                throw new UncheckedIOException(e);
            }
        }
        return sb.toString();
    }
}
