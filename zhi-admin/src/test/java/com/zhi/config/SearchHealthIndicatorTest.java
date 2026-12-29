package com.zhi.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.Status;

import com.zhi.system.service.IArticleService;

/** FULLTEXT 降级状态在 Actuator health 中可见，但不会把整体健康拉成 DOWN（避免误重启）。 */
class SearchHealthIndicatorTest
{
    @Test
    void reportsDegradedDetailWithoutChangingOverallStatus()
    {
        IArticleService articleService = mock(IArticleService.class);
        when(articleService.isFullTextDegraded()).thenReturn(true);

        Health health = new SearchHealthIndicator(articleService).health();

        assertEquals(Status.UP, health.getStatus(), "降级不是故障，不应触发容器健康检查失败");
        assertEquals(Boolean.TRUE, health.getDetails().get("fulltextDegraded"));
        assertEquals(true, String.valueOf(health.getDetails().get("hint")).contains("ft_article_title_content"));
    }

    @Test
    void reportsHealthyWhenFulltextAvailable()
    {
        IArticleService articleService = mock(IArticleService.class);
        when(articleService.isFullTextDegraded()).thenReturn(false);

        Health health = new SearchHealthIndicator(articleService).health();

        assertEquals(Status.UP, health.getStatus());
        assertEquals(Boolean.FALSE, health.getDetails().get("fulltextDegraded"));
    }
}
