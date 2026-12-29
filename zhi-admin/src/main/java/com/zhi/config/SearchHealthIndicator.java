package com.zhi.config;

import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

import com.zhi.system.service.IArticleService;

/**
 * 全文检索健康指示。
 *
 * <p>FULLTEXT 索引缺失时搜索会自动降级为 LIKE（有 300 秒重试窗口），功能不中断但性能显著变差；
 * 此前该状态只体现在一行 WARN 日志里。这里把它暴露为 Actuator health 的 detail
 * （保持 overall UP，避免因降级触发容器健康检查误重启），运维可从
 * {@code /manage/actuator/health} 的 {@code search.fulltextDegraded} 看到。</p>
 */
@Component("searchHealth")
public class SearchHealthIndicator implements HealthIndicator
{
    private final IArticleService articleService;

    public SearchHealthIndicator(IArticleService articleService)
    {
        this.articleService = articleService;
    }

    @Override
    public Health health()
    {
        boolean degraded = articleService.isFullTextDegraded();
        return Health.up()
            .withDetail("fulltextDegraded", degraded)
            .withDetail("hint", degraded
                ? "全文索引缺失或异常，当前使用 LIKE 降级查询；请检查 ft_article_title_content"
                : "全文检索正常")
            .build();
    }
}
