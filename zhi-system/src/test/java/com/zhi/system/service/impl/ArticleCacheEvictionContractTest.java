package com.zhi.system.service.impl;

import com.zhi.common.cache.annotation.SiteCacheEvict;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 缓存失效契约测试。
 *
 * 背景（真实缺陷）：{@code searchArticles} 带 {@code @SiteCacheable(key = "zhi:search:...", ttl = 10min)}，
 * 但 {@code insertArticle} 曾**不带任何失效注解** —— 新增文章后前台搜索最长 10 分钟返回旧结果
 * （"新发布内容搜不到"）。当时只有 update/delete/置顶/推荐 等路径恰好带 {@code keyPattern="zhi:*"}
 * 顺带清掉搜索缓存，属"靠巧合成立"。
 *
 * 本测试锁定：写文章的方法必须带能覆盖 {@code sitecache:search:*} / {@code sitecache:hot:*} 等
 * {@code @SiteCacheable} 前缀的失效注解。
 *
 * 注意语义：{@code keyPattern} 走 deleteByPattern（Redis SCAN MATCH，支持通配符），
 * 而 {@code value()} 是**字面**删除、不支持通配符 —— 所以带 {@code *} 的 value 条目是无效的，
 * 本测试据此只认 keyPattern / allEntries。
 *
 * 另：内容缓存必须与 zhi: 前缀下的浏览量缓冲、去重、限流/冷却键隔离，
 * 否则一次文章保存就会清掉未落库的浏览量并重置限流。
 */
class ArticleCacheEvictionContractTest
{
    /** 这些是 @SiteCacheable 实际写入的键前缀（独立内容缓存命名空间），写路径必须能清掉它们 */
    private static final String[] CACHEABLE_PREFIXES = {
        "sitecache:search:", "sitecache:hot:", "sitecache:article", "sitecache:article:list"
    };

    /** 与内容缓存共用过 zhi: 前缀、绝不能被文章写路径清除的运行态键 */
    private static final String[] PROTECTED_KEYS = {
        "zhi:article:view:42",
        "zhi:article:viewed:42:1.2.3.4",
        "zhi:article:pv:42:2026-12-27",
        "zhi:article:uv:42:1.2.3.4",
        "zhi:message:cooldown:ip1.2.3.4",
        "zhi:friendLink:apply:1.2.3.4-FriendLinkController-apply",
        "zhi:search:1.2.3.4-FrontController-searchArticles",
        "zhi:view:1.2.3.4-FrontController-addArticleView",
        "zhi:comment:1.2.3.4-FrontController-addComment",
        "zhi:like:42:1.2.3.4",
        "zhi:page:viewed:1:1.2.3.4",
        "zhi:visit:day:2026-12-27"
    };

    /** 写文章的方法：新增/修改/删除/状态变更都会影响前台列表与搜索结果 */
    private static final String[] WRITE_METHODS = {
        "insertArticle", "updateArticle", "deleteArticleByIds", "deleteArticleById",
        "restoreArticleByIds", "purgeArticleByIds",
        "updateArticleStatus", "updateArticleTopStatus", "updateArticleRecommendStatus",
        "restoreArticleRevision"
    };
    // publishScheduledArticles 不在本契约内：它每分钟被调度，改为「实际发布行数>0 时
    // 程序化 deleteByPattern("sitecache:*")」，不能碰 zhi:* 的浏览量缓冲/去重/限流键，
    // 行为由 ArticleServiceImplTest#publishScheduledArticlesEvictsCacheOnlyWhenPublished 锁定

    @Test
    void writeMethodsMustEvictCachesCoveringEveryCacheablePrefix()
    {
        List<String> problems = new ArrayList<>();
        for (String name : WRITE_METHODS)
        {
            Method m = findMethod(name);
            assertTrue(m != null, "未找到方法 " + name + "，方法可能已改名");
            SiteCacheEvict evict = m.getAnnotation(SiteCacheEvict.class);
            if (evict == null)
            {
                problems.add(name + " 缺少 @SiteCacheEvict（写路径必须清前台缓存）");
                continue;
            }
            if (evict.allEntries())
            {
                continue; // 清全部，覆盖所有前缀
            }
            String pattern = evict.keyPattern();
            if (pattern.isEmpty())
            {
                problems.add(name + " 的 @SiteCacheEvict 未设置 keyPattern（value() 不支持通配符）");
                continue;
            }
            for (String prefix : CACHEABLE_PREFIXES)
            {
                // keyPattern 形如 "zhi:*"，须能匹配该前缀
                String head = prefix.replaceAll(":$", "");
                if (!matches(pattern, head))
                {
                    problems.add(name + " 的 keyPattern=\"" + pattern + "\" 覆盖不到 " + prefix);
                }
            }
        }
        assertTrue(problems.isEmpty(), "缓存失效覆盖不足：\n  " + String.join("\n  ", problems));
    }

    /**
     * 回归守卫：{@code insertArticle} 必须带失效注解 —— 这是本次修复的具体缺陷。
     */
    @Test
    void insertArticleMustEvictSearchCache()
    {
        Method m = findMethod("insertArticle");
        assertTrue(m != null, "未找到 insertArticle");
        SiteCacheEvict evict = m.getAnnotation(SiteCacheEvict.class);
        assertFalse(evict == null, "insertArticle 必须带 @SiteCacheEvict，否则新增文章后搜索/热门列表过期");
        assertTrue(evict.allEntries() || !evict.keyPattern().isEmpty(),
            "insertArticle 的失效注解必须真正生效（allEntries=true 或非空 keyPattern）");
    }

    /**
     * 语义守卫：value() 是字面删除，带通配符的条目会静默失效 —— 禁止这种写法。
     */
    @Test
    void evictValueMustNotContainWildcards()
    {
        List<String> problems = new ArrayList<>();
        for (Method m : ArticleServiceImpl.class.getDeclaredMethods())
        {
            SiteCacheEvict evict = m.getAnnotation(SiteCacheEvict.class);
            if (evict == null)
            {
                continue;
            }
            for (String v : evict.value())
            {
                if (v.contains("*"))
                {
                    problems.add(m.getName() + " 的 value() 含通配符 \"" + v
                        + "\"（value 为字面删除，通配符不会生效，应改用 keyPattern）");
                }
            }
        }
        assertTrue(problems.isEmpty(), "无效的失效写法：\n  " + String.join("\n  ", problems));
    }

    /**
     * 缓存失效只清内容缓存：所有写文章方法的 @SiteCacheEvict 不得命中运行态键
     * （浏览量缓冲、24h 去重、留言冷却、IP 限流等）。allEntries 走 SiteCacheManager.clearAllCache，
     * 后者只清 sitecache:* 与设置/友链键，故允许。
     */
    @Test
    void evictionsMustNeverHitOperationalKeys()
    {
        List<String> problems = new ArrayList<>();
        for (String name : WRITE_METHODS)
        {
            Method m = findMethod(name);
            assertTrue(m != null, "未找到方法 " + name);
            SiteCacheEvict evict = m.getAnnotation(SiteCacheEvict.class);
            assertTrue(evict != null, name + " 缺少 @SiteCacheEvict");
            if (evict.allEntries())
            {
                continue;
            }
            for (String key : PROTECTED_KEYS)
            {
                if (matches(evict.keyPattern(), key))
                {
                    problems.add(name + " 的 keyPattern=\"" + evict.keyPattern() + "\" 会清掉运行态键 " + key);
                }
                for (String v : evict.value())
                {
                    if (key.equals(v))
                    {
                        problems.add(name + " 的 value() 会删除运行态键 " + key);
                    }
                }
            }
        }
        assertTrue(problems.isEmpty(), "缓存失效误伤运行态键：\n  " + String.join("\n  ", problems));
    }

    /** 定时发布等程序化清理不得回退到 zhi:* 全局通配 */
    @Test
    void programmaticEvictionMustUseSiteCacheNamespace() throws Exception
    {
        String source = Files.readString(
            Path.of("src/main/java/com/zhi/system/service/impl/ArticleServiceImpl.java"));
        assertFalse(source.contains("deleteByPattern(\"zhi:*\")"),
            "程序化清理不得使用 deleteByPattern(\"zhi:*\")，会清掉浏览量缓冲/限流键");
        assertTrue(source.contains("deleteByPattern(\"sitecache:*\")"),
            "定时发布应使用独立的 sitecache:* 内容缓存命名空间");
    }

    /** 极简 glob 匹配：仅需支持 `sitecache:*` / `zhi:*` 形式 */
    private static boolean matches(String pattern, String keyHead)
    {
        String regex = "^" + pattern.replace(".", "\\.").replace("*", ".*") + "$";
        // pattern=zhi:* 时，regex=^zhi:.*$，keyHead=zhi:search 应命中
        return keyHead.matches(regex) || (keyHead + ":x").matches(regex);
    }

    private static Method findMethod(String name)
    {
        return Arrays.stream(ArticleServiceImpl.class.getDeclaredMethods())
            .filter(m -> m.getName().equals(name))
            .findFirst()
            .orElse(null);
    }
}
