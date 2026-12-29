package com.zhi.web.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.zhi.framework.security.filter.JwtAuthenticationTokenFilter;

/**
 * 强制改密拦截面的完整性守卫。
 *
 * <p>{@code JwtAuthenticationTokenFilter} 用的是「枚举后台命名空间」的黑名单：仍在使用默认口令的
 * 会话只能访问改密接口与前台公开接口。黑名单的问题在于**新增命名空间时不会失败**——
 * 统计接口就挂在 {@code /statistics}、{@code /system-stats} 两个非 {@code /system} 前缀下，
 * 曾经让未改密的 admin 直接读全站 PV/UV、线索与用户统计。</p>
 *
 * <p>本测试扫描全部控制器声明的类级路径，要求每一条都被显式归入三类之一：
 * 前台公开（不拦）、后台管理（必须拦）、SPA 回落（不拦，否则连改密页都打不开）。
 * 出现无法归类的第四类就直接失败，从而把「加了新前缀忘了同步拦截」变成编译期之后的第一道闸。</p>
 */
class PasswordChangeGateContractTest
{
    /** 扫描范围：站点业务控制器 + 后台/前台 Web 控制器 */
    private static final List<String> CONTROLLER_PACKAGES = List.of(
        "com/zhi/system/controller",
        "com/zhi/web/controller"
    );

    /** 前台公开接口：默认口令会话也必须能用（否则连站点首页/改密页都打不开） */
    private static final List<String> PUBLIC_PREFIXES = List.of("/api", "/auth", "/common/site");

    /** SPA 路由回落：返回 index.html，不属于数据接口 */
    private static final Set<String> SPA_FALLBACK_PATHS = Set.of("/", "/admin/**");

    /** 后台管理命名空间：必须被拦截 */
    private static final List<String> MANAGEMENT_PREFIXES = List.of(
        "/system", "/monitor", "/tool", "/manage", "/statistics", "/system-stats", "/common"
    );

    @Test
    @DisplayName("每个控制器命名空间都被显式归类，且后台命名空间一律被拦截")
    void everyControllerNamespaceIsClassified() throws IOException
    {
        Set<String> managed = new LinkedHashSet<>();
        for (String pkg : CONTROLLER_PACKAGES)
        {
            for (Class<?> controller : scanControllers(pkg))
            {
                if (!controller.isAnnotationPresent(RestController.class))
                {
                    continue;
                }
                RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(controller, RequestMapping.class);
                if (mapping == null)
                {
                    continue;
                }
                managed.addAll(List.of(mapping.value().length == 0 ? new String[] { "" } : mapping.value()));
            }
        }

        assertFalse(managed.isEmpty(), "未扫描到任何控制器映射，扫描逻辑可能已失效");

        List<String> unclassified = new ArrayList<>();
        List<String> notBlocked = new ArrayList<>();
        for (String path : managed)
        {
            if (SPA_FALLBACK_PATHS.contains(path) || isPublic(path))
            {
                assertFalse(blocks(path + "/sample"), "公开/回落路径被误拦：" + path);
                continue;
            }
            if (isManagement(path))
            {
                if (!blocks(path + "/sample"))
                {
                    notBlocked.add(path);
                }
                continue;
            }
            unclassified.add(path);
        }

        assertTrue(unclassified.isEmpty(),
            "以下控制器命名空间既不是前台公开也不是已知后台前缀，必须显式归类（新后台接口应加入拦截清单）："
                + unclassified);
        assertTrue(notBlocked.isEmpty(),
            "以下后台命名空间未被强制改密拦截，默认口令会话可直接读取：" + notBlocked);
    }

    @Test
    @DisplayName("统计与系统管理等后台前缀确实被拦，改密接口本身放行")
    void statisticsNamespacesAreBlockedWhileSelfServicePasses()
    {
        assertTrue(blocks("/statistics/daily/pvuv"));
        assertTrue(blocks("/system-stats/overview"));
        assertTrue(blocks("/system/user/list"));
        assertTrue(blocks("/monitor/cache/list"));
        assertTrue(blocks("/common/download"));
        assertFalse(blocks("/system/user/profile/updatePwd"), "改密接口自身必须放行，否则死锁");
        assertFalse(blocks("/api/article/1"));
        assertFalse(blocks("/api/auth/send-reset-code"));
        assertFalse(blocks("/common/site/setting"));
    }

    /** OPTIONS 预检不能拦，否则浏览器跨域下前端拿不到真实结论 */
    @Test
    @DisplayName("预检请求不受拦截影响")
    void preflightIsNeverBlocked()
    {
        MockHttpServletRequest request = new MockHttpServletRequest("OPTIONS", "/system/user/list");

        assertFalse(JwtAuthenticationTokenFilter.blocksForcedPasswordChange(request));
    }

    private boolean blocks(String uri)
    {
        return JwtAuthenticationTokenFilter.blocksForcedPasswordChange(
            new MockHttpServletRequest("GET", uri));
    }

    private boolean isPublic(String path)
    {
        return PUBLIC_PREFIXES.stream().anyMatch(prefix -> path.equals(prefix) || path.startsWith(prefix + "/")
            || path.startsWith(prefix));
    }

    private boolean isManagement(String path)
    {
        return MANAGEMENT_PREFIXES.stream().anyMatch(path::startsWith);
    }

    private List<Class<?>> scanControllers(String packagePath) throws IOException
    {
        List<Class<?>> controllers = new ArrayList<>();
        Set<String> classNames = new LinkedHashSet<>();
        Enumeration<URL> resources = Thread.currentThread().getContextClassLoader().getResources(packagePath);
        while (resources.hasMoreElements())
        {
            URL url = resources.nextElement();
            if (url.getPath().contains("test-classes"))
            {
                continue;
            }
            if ("file".equals(url.getProtocol()))
            {
                Path root = Path.of(url.getPath());
                try (Stream<Path> walk = Files.walk(root))
                {
                    walk.filter(p -> p.toString().endsWith(".class")).forEach(p -> classNames.add(
                        packagePath.replace('/', '.') + "."
                            + root.relativize(p).toString().replace(File.separatorChar, '.').replace(".class", "")));
                }
            }
            else if ("jar".equals(url.getProtocol()))
            {
                String jarPath = url.getPath().substring(5, url.getPath().indexOf('!'));
                try (JarFile jar = new JarFile(jarPath))
                {
                    Enumeration<JarEntry> entries = jar.entries();
                    while (entries.hasMoreElements())
                    {
                        String name = entries.nextElement().getName();
                        if (name.startsWith(packagePath) && name.endsWith(".class"))
                        {
                            classNames.add(name.substring(0, name.length() - 6).replace('/', '.'));
                        }
                    }
                }
            }
        }
        for (String name : classNames)
        {
            try
            {
                controllers.add(Class.forName(name, false, Thread.currentThread().getContextClassLoader()));
            }
            catch (Throwable ignored)
            {
                // 内部类/被移除的类不影响契约判定
            }
        }
        return controllers;
    }
}
