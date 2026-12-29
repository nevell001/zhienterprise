package com.zhi.common.cache.aspect;

import com.zhi.common.cache.SiteCacheManager;
import com.zhi.common.cache.annotation.SiteCacheable;
import com.zhi.common.cache.annotation.SiteCacheEvict;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 缓存切面处理器
 * 处理 @SiteCacheable 和 @SiteCacheEvict 注解
 * 
 * @author nevell
 * @since 2025-12-20
 */
@Slf4j
@Aspect
@Component
@Order(1)
public class CacheAspect
{
    /** 键片段超过该长度就压缩成哈希，避免长正文进 Redis 键 */
    private static final int MAX_KEY_FRAGMENT_LENGTH = 64;

    /**
     * 空结果占位值。
     *
     * <p>只缓存非 null 结果意味着「查不存在的 id/slug」永远不会命中缓存：扫描器遍历不存在的内容
     * 就能稳定把每次请求都打成一次数据库查询。这里用一个几乎不可能与真实值撞车的哨兵把 null
     * 也缓存一小会儿。注意空集合是**非 null** 值，本来就按完整 TTL 缓存，不走这条路径。</p>
     */
    private static final String NULL_SENTINEL = "__sitecache:null__";

    /** 空结果占位的最长存活时间（秒）—— 宁可短，避免新建内容后长时间查不到 */
    private static final long NULL_TTL_MAX_SECONDS = 60L;

    /** 单飞锁存活时间（秒）：持锁者崩溃时靠它自动释放 */
    private static final long FETCH_LOCK_SECONDS = 5L;

    /** 非回源者等待结果的最长时间与轮询间隔（毫秒）；等不到就自己查，绝不无限等 */
    private static final long FETCH_WAIT_MILLIS = 200L;
    private static final long FETCH_POLL_MILLIS = 20L;

    /** TTL 抖动比例：同一批被清的键若 TTL 完全相同，会在同一秒集中过期形成二次雪崩 */
    private static final double TTL_JITTER_RATIO = 0.1D;

    @Autowired
    private SiteCacheManager siteCacheManager;

    /**
     * 处理 @SiteCacheable 注解
     */
    @Around("@annotation(siteCacheable)")
    public Object handleCacheable(ProceedingJoinPoint joinPoint, SiteCacheable siteCacheable) throws Throwable {
        String cacheKey = buildCacheKey(joinPoint, siteCacheable.key());
        log.debug("🔍 CacheAspect: 缓存键 = {}", cacheKey);

        try {
            // 尝试从缓存获取
            Object cachedValue = siteCacheManager.get(cacheKey, Object.class);
            if (cachedValue != null) {
                if (NULL_SENTINEL.equals(cachedValue)) {
                    log.debug("✅ CacheAspect: 命中空结果占位，key = {}", cacheKey);
                    return null;
                }
                log.debug("✅ CacheAspect: 缓存命中，key = {}", cacheKey);
                return cachedValue;
            }
        } catch (Exception e) {
            // 缓存读取失败只降级为回源查询，绝不能把业务异常吞掉后再执行第二遍原方法
            log.error("Cache read failed, fall back to target method, key = {}", cacheKey, e);
        }

        log.debug("❌ CacheAspect: 缓存未命中，key = {}", cacheKey);

        // 单飞：缓存被整批清掉后的第一波并发只放一个请求回源，其余短暂等待复用结果，
        // 避免「发布一次 → 搜索/热门/标签云同时穿透到 MySQL」
        String lockKey = cacheKey + ":fetch";
        String token = java.util.UUID.randomUUID().toString();
        boolean leader = siteCacheManager.tryAcquireFetch(lockKey, token, FETCH_LOCK_SECONDS, TimeUnit.SECONDS);
        if (!leader) {
            Object followed = waitForCacheValue(cacheKey);
            if (followed != NOT_FOUND) {
                return NULL_SENTINEL.equals(followed) ? null : followed;
            }
            // 等不到（持锁者失败或超时）就自己回源，正确性优先于省一次查询
        }

        try {
            // 缓存未命中，执行原方法；业务异常原样上抛，不重试
            Object result = joinPoint.proceed();

            // 将结果存入缓存（写缓存失败不影响业务结果）
            try {
                long ttl = siteCacheable.ttl();
                TimeUnit timeUnit = siteCacheable.timeUnit();
                if (result != null) {
                    // 先换算成秒再加抖动：10 分钟 ±10% 按分钟取整只有 9/10/11 三档，
                    // 绝大多数键仍会落在同一个 600 秒上，集中过期并没有被打破
                    long jitteredSeconds = withJitter(timeUnit.toSeconds(ttl));
                    siteCacheManager.set(cacheKey, result, jitteredSeconds, TimeUnit.SECONDS);
                    log.debug("CacheAspect: 已缓存结果，key = {}, TTL = {}s（含抖动）", cacheKey, jitteredSeconds);
                } else {
                    // null 也占位，但窗口更短
                    long nullTtl = Math.min(NULL_TTL_MAX_SECONDS,
                        Math.max(5L, timeUnit.toSeconds(ttl) / 4));
                    siteCacheManager.set(cacheKey, NULL_SENTINEL, nullTtl, TimeUnit.SECONDS);
                    log.debug("CacheAspect: 缓存空结果占位，key = {}, TTL = {}s", cacheKey, nullTtl);
                }
            } catch (Exception e) {
                log.error("Cache write failed, key = {}", cacheKey, e);
            }

            return result;
        } finally {
            if (leader) {
                try {
                    siteCacheManager.releaseFetch(lockKey, token);
                } catch (Exception e) {
                    log.error("Cache fetch lock release failed, key = {}", lockKey, e);
                }
            }
        }
    }

    /** 缓存里确实没有值时的标记（不能用 null 表示，null 本身是被缓存的一种结果） */
    private static final Object NOT_FOUND = new Object();

    /**
     * 非回源请求短暂等待 leader 写入结果。
     *
     * <p>上限 200ms，等不到就返回未命中由调用方自行回源：宁可多打一次数据库，
     * 也不能因为持锁线程异常/超时把请求挂死。</p>
     */
    private Object waitForCacheValue(String cacheKey) {
        long waited = 0L;
        while (waited < FETCH_WAIT_MILLIS) {
            try {
                Thread.sleep(FETCH_POLL_MILLIS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return NOT_FOUND;
            }
            waited += FETCH_POLL_MILLIS;
            try {
                Object value = siteCacheManager.get(cacheKey, Object.class);
                if (value != null) {
                    return value;
                }
            } catch (Exception e) {
                log.error("Cache poll failed, key = {}", cacheKey, e);
                return NOT_FOUND;
            }
        }
        return NOT_FOUND;
    }

    /** TTL 加 ±10% 抖动，避免同批缓存集中过期 */
    private long withJitter(long ttlSeconds) {
        if (ttlSeconds <= 2) {
            return Math.max(1L, ttlSeconds);
        }
        double factor = 1D + (java.util.concurrent.ThreadLocalRandom.current().nextDouble() * 2 - 1) * TTL_JITTER_RATIO;
        return Math.max(1L, Math.round(ttlSeconds * factor));
    }

    /**
     * 处理 @SiteCacheEvict 注解
     */
    @Around("@annotation(siteCacheEvict)")
    public Object handleCacheEvict(ProceedingJoinPoint joinPoint, SiteCacheEvict siteCacheEvict) throws Throwable {
        // 先执行原方法；业务异常原样上抛，不能在 catch 里再次 proceed（会重跑写入/查询）
        Object result = joinPoint.proceed();

        try {
            // 执行缓存清除；清缓存失败只记录，不影响已经成功的业务结果
            if (siteCacheEvict.allEntries()) {
                // 清除所有站点相关缓存
                siteCacheManager.clearAllCache();
                log.debug("Evicted all site cache entries");
            } else {
                // 清除指定缓存
                String[] keys = siteCacheEvict.value();
                for (String key : keys) {
                    String resolvedKey = resolveSpEL(key, joinPoint);
                    siteCacheManager.delete(resolvedKey);
                    log.debug("Evicted cache key: {}", resolvedKey);
                }
                
                // 如果指定了keyPattern，按模式清除
                if (!siteCacheEvict.keyPattern().isEmpty()) {
                    siteCacheManager.deleteByPattern(siteCacheEvict.keyPattern());
                    log.debug("Evicted cache keys with pattern: {}", siteCacheEvict.keyPattern());
                }
            }
        } catch (Exception e) {
            log.error("Cache eviction failed", e);
        }

        return result;
    }

    /**
     * 构建缓存键
     */
    private String buildCacheKey(ProceedingJoinPoint joinPoint, String keyExpression) {
        if (keyExpression.isEmpty()) {
            // 如果没有指定key，使用方法签名生成默认key
            MethodSignature signature = (MethodSignature) joinPoint.getSignature();
            return generateDefaultKey(signature, joinPoint.getArgs());
        }

        // 解析SpEL表达式或使用字符串模板
        String resolvedKey = resolveSpEL(keyExpression, joinPoint);
        resolvedKey = appendPageInfo(resolvedKey);
        log.debug("CacheAspect: 缓存键解析 - 原始表达式: {}, 解析结果: {}", keyExpression, resolvedKey);
        return resolvedKey;
    }

    /**
     * 键片段：字符串化参数，过长（例如 Article.toString() 含正文）时只保留哈希与长度，
     * 避免 Redis 键被撑到几十 KB，同时保持"参数不同 → 键不同"。
     *
     * <p>压缩时必须用内容哈希，不能用 {@code String.hashCode()}：那是 32 位多项式哈希，
     * 碰撞是**可构造**的（{@code "Aa"} 与 {@code "BB"} 哈希值相同），再拼上长度也一样，
     * 两个不同的查询参数就会命中同一个缓存键、互相返回对方的结果。
     * 这里改用 SHA-256 截断 16 位十六进制（64 位空间），并保留长度做二次区分。</p>
     */
    private String keyFragment(Object value) {
        if (value == null) {
            return "null";
        }
        String text = value.toString();
        if (text.length() <= MAX_KEY_FRAGMENT_LENGTH) {
            return text;
        }
        return "s" + sha256HexPrefix(text) + "L" + text.length();
    }

    /** SHA-256 前 16 个十六进制字符；JVM 必然支持 SHA-256，异常时退回不压缩以保证正确性 */
    private String sha256HexPrefix(String text) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                .digest(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(16);
            for (int i = 0; i < 8; i++) {
                sb.append(Character.forDigit((digest[i] >> 4) & 0xF, 16));
                sb.append(Character.forDigit(digest[i] & 0xF, 16));
            }
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            log.error("SHA-256 不可用，缓存键退回使用完整参数串", e);
            return text;
        }
    }

    /**
     * 附加当前分页信息。
     *
     * <p>分页参数由 PageHelper 放在线程变量里（调用方先 {@code startPage()} 再进方法），
     * 并不在方法签名上，因此缓存键里原本没有页码 —— 第 1 页结果被缓存后，第 2/3 页会命中
     * 同一键并返回第 1 页数据（搜索接口就这样串过页）。这里统一把激活的页码/页大小并进键。</p>
     */
    private String appendPageInfo(String key) {
        try {
            com.github.pagehelper.Page<?> page = com.github.pagehelper.PageHelper.getLocalPage();
            if (page != null && page.getPageNum() > 0) {
                return key + ":p" + page.getPageNum() + ":s" + page.getPageSize();
            }
        } catch (Throwable ignored) {
            // PageHelper 不可用时保持原键
        }
        return key;
    }

    /**
     * 生成默认缓存键
     */
    private String generateDefaultKey(MethodSignature signature, Object[] args) {
        StringBuilder keyBuilder = new StringBuilder();
        keyBuilder.append(signature.getDeclaringType().getSimpleName())
                  .append(".")
                  .append(signature.getMethod().getName());
        
        if (args.length > 0) {
            keyBuilder.append(":");
            for (int i = 0; i < args.length; i++) {
                if (i > 0) {
                    keyBuilder.append(",");
                }
                keyBuilder.append(args[i] != null ? args[i].toString() : "null");
            }
        }
        
        return keyBuilder.toString();
    }

    /**
     * 解析SpEL表达式或字符串模板
     * 简化实现，支持常见的参数引用
     */
    private String resolveSpEL(String expression, ProceedingJoinPoint joinPoint) {
        log.debug("resolveSpEL: 开始解析表达式 = {}", expression);
        
        // 检查是否包含需要解析的参数引用（#开头的内容）
        if (expression.contains("#")) {
            // 简化的SpEL解析
            MethodSignature signature = (MethodSignature) joinPoint.getSignature();
            String[] paramNames = signature.getParameterNames();
            Object[] args = joinPoint.getArgs();

            log.debug("resolveSpEL: 参数名数组 = {}", java.util.Arrays.toString(paramNames));
            log.debug("resolveSpEL: 参数值数组 = {}", java.util.Arrays.toString(args));

            String result = expression;

            // 首先处理按索引的引用 #p0, #p1, ..., #a0, #a1, ...
            for (int i = 0; i < args.length; i++) {
                Object argValue = args[i];

                // 替换 #p[i]
                result = replacePlaceholder(result, "p" + i, keyFragment(argValue));
                // 替换 #a[i] (Spring 也支持这种格式)
                result = replacePlaceholder(result, "a" + i, keyFragment(argValue));
            }

            // 然后处理按参数名的引用 #paramName
            if (paramNames != null && paramNames.length > 0) {
                // 长参数名优先，且只匹配完整标识符，避免 #article 误替换 #articleType 的前缀
                Integer[] order = new Integer[paramNames.length];
                for (int i = 0; i < order.length; i++) {
                    order[i] = i;
                }
                java.util.Arrays.sort(order, (a, b) -> Integer.compare(
                    paramNames[b].length(), paramNames[a].length()));
                for (int idx : order) {
                    String paramName = paramNames[idx];
                    if (idx >= args.length) {
                        continue;
                    }
                    Object argValue = args[idx];
                    log.debug("resolveSpEL: 处理参数名 = {}, 值 = {}", paramName, argValue);
                    result = replacePlaceholder(result, paramName, keyFragment(argValue));
                }
            }

            log.debug("resolveSpEL: 解析完成，结果 = {}", result);
            return result;
        } else {
            // 普通字符串，直接返回
            log.debug("resolveSpEL: 普通字符串，直接返回 = {}", expression);
            return expression;
        }
    }

    /** 按完整占位符替换：#name 不匹配 #nameLonger；替换值中的 $ / \\ 按字面量处理 */
    private String replacePlaceholder(String expression, String token, String value) {
        String regex = "#" + Pattern.quote(token) + "(?![A-Za-z0-9_])";
        return Pattern.compile(regex).matcher(expression).replaceAll(Matcher.quoteReplacement(value));
    }
}
