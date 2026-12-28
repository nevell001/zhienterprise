package com.zhi.system.service.impl;

import com.zhi.common.cache.annotation.SiteCacheable;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * 缓存键注解约定：CacheAspect 只做占位符替换，不会执行 SpEL 方法调用。
 * key 里写 .hashCode() 只会把该文本原样拼进 Redis 键，既误导维护者，也容易在后续改造时造成不可预期行为。
 */
class CacheKeyAnnotationContractTest
{
    private static final List<Class<?>> CACHEABLE_SERVICES = List.of(
        CategoryServiceImpl.class, TagServiceImpl.class, ArticleServiceImpl.class);

    @Test
    void cacheableKeysMustNotContainHashCodeLiterals()
    {
        for (Class<?> service : CACHEABLE_SERVICES)
        {
            for (Method method : service.getDeclaredMethods())
            {
                SiteCacheable annotation = method.getAnnotation(SiteCacheable.class);
                if (annotation == null)
                {
                    continue;
                }
                assertFalse(annotation.key().contains(".hashCode()"),
                    service.getSimpleName() + "#" + method.getName()
                        + " 的缓存键不应包含 .hashCode() 字面量");
            }
        }
    }
}
